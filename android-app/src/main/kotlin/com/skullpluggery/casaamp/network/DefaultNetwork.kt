package com.skullpluggery.casaamp.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    current.value = network
                }

                // The loss of the old network can be told after the new one is there.
                override fun onLost(network: Network) {
                    current.compareAndSet(network, null)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    _metered.value = networkCapabilities.isMetered
                }
            },
        )
    }
}
