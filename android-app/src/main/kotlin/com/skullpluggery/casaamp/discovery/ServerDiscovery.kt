package com.skullpluggery.casaamp.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.discoveredServerOf
import com.skullpluggery.casaamp.core.server.MAX_FOUND_SERVERS
import com.skullpluggery.casaamp.core.server.ServerSource
import com.skullpluggery.casaamp.playback.playbackLog
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SERVICE_TYPE = "_mass._tcp"
private val scanTime = 5.seconds
private val resolveTime = 1.5.seconds
private val busyRetryDelay = 200.milliseconds

private val log = playbackLog("Discovery")

internal class Resolution(val server: DiscoveredServer?, val errorCode: Int? = null)

/* A stale announcement never resolves, so each gets a short time of its own, or it would hold back the servers after it.
   Before Android 14 a resolve cannot be ended, and until it ends by itself every other one fails as already active:
   those go back in the queue, for as long as the scan runs. */
internal fun <T> resolvedServers(seen: Channel<T>, resolve: suspend (T) -> Resolution): Flow<DiscoveredServer> = flow {
    for (service in seen) {
        val resolution = withTimeoutOrNull(resolveTime) { resolve(service) }
        when (val error = resolution?.errorCode) {
            NsdManager.FAILURE_ALREADY_ACTIVE -> {
                delay(busyRetryDelay)
                seen.trySend(service)
            }
            null -> if (resolution == null) log.w { "a service did not resolve in time" } else resolution.server?.let { emit(it) }
            else -> log.w { "a service did not resolve: error $error" }
        }
    }
}

/* Music Assistant announces itself as _mass._tcp with its server info as the TXT properties
   (controllers/discovery/controller.py in the server). NsdManager runs in the system's mDNS
   service, so the app needs no multicast lock for it. ServerPickerState sees to the local network permission. */
class ServerDiscovery(context: Context, private val duration: Duration = scanTime) : ServerSource {
    private val nsd = context.getSystemService(NsdManager::class.java)

    override fun scan(): Flow<DiscoveredServer> = channelFlow {
        val seen = Channel<NsdServiceInfo>(capacity = MAX_FOUND_SERVERS, onBufferOverflow = BufferOverflow.DROP_LATEST)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                seen.trySend(info)
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                seen.close()
            }

            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        try {
            withTimeoutOrNull(duration) {
                resolvedServers(seen, ::resolve).collect(::send)
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
            seen.close()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo): Resolution = suspendCancellableCoroutine { done ->
        val listener = object : NsdManager.ResolveListener {
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                done.resume(Resolution(serverOf(resolved)))
            }

            override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) {
                done.resume(Resolution(null, errorCode))
            }
        }
        nsd.resolveService(info, listener)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            done.invokeOnCancellation { runCatching { nsd.stopServiceResolution(listener) } }
        }
    }

    @Suppress("DEPRECATION")
    private fun serverOf(info: NsdServiceInfo): DiscoveredServer? {
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.hostAddresses else listOfNotNull(info.host)
        val host = addresses.filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && !it.isAnyLocalAddress && !it.isMulticastAddress }
            ?.hostAddress ?: return null
        val properties = info.attributes.mapValues { (_, value) -> value?.toString(Charsets.UTF_8).orEmpty() }
        return discoveredServerOf(host, info.port, properties)
    }
}
