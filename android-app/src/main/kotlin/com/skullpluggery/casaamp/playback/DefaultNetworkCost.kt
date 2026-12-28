package com.skullpluggery.casaamp.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.skullpluggery.casaamp.core.audio.NetworkCost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val NetworkCapabilities.isMetered: Boolean get() = !hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

class DefaultNetworkCost(context: Context) : NetworkCost {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val _metered = MutableStateFlow(manager.activeNetwork?.let(manager::getNetworkCapabilities)?.isMetered == true)
    override val metered: StateFlow<Boolean> = _metered.asStateFlow()

    init {
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    _metered.value = networkCapabilities.isMetered
                }
            },
        )
    }
}
