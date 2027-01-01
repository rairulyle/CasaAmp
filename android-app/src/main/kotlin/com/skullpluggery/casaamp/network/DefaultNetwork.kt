package com.skullpluggery.casaamp.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.skullpluggery.casaamp.core.audio.NetworkCost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val NetworkCapabilities.isMetered: Boolean get() = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

/** The network that Android gives the app, watched once for everything in the app that depends on it. */
class DefaultNetwork(context: Context, scope: CoroutineScope) : NetworkCost {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val _metered = MutableStateFlow(manager.activeNetwork?.let(manager::getNetworkCapabilities)?.isMetered == true)
    override val metered: StateFlow<Boolean> = _metered.asStateFlow()

    private val current = MutableStateFlow(manager.activeNetwork)
    val online: StateFlow<Boolean> = current.map { it != null }.stateIn(scope, SharingStarted.Eagerly, current.value != null)

    private val _usable = MutableStateFlow<Network?>(null)

    /** Null while there is none, or while the system keeps the app from it, as it does in the background. A change from one
     *  network to another is a new value, with no null between. */
    val usable: StateFlow<Network?> = _usable.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    current.value = network
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) _usable.value = network
                }

                // From Android 10 on, always called after onAvailable too.
                override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                    _usable.value = network.takeUnless { blocked }
                }

                // The loss of the old network can be told after the new one is there.
                override fun onLost(network: Network) {
                    current.compareAndSet(network, null)
                    _usable.compareAndSet(network, null)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    _metered.value = networkCapabilities.isMetered
                }
            },
        )
    }
}
