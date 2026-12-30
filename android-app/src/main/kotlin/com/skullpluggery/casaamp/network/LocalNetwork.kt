package com.skullpluggery.casaamp.network

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import java.net.InetAddress

/* The first Android version that guards the local network. It grants the permission by itself to an app with a lower target. */
private const val GUARDED_SINCE = 37

const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

fun localNetworkAccess(context: Context): LocalNetworkAccess = when {
    Build.VERSION.SDK_INT < GUARDED_SINCE -> LocalNetworkAccess.NOT_NEEDED
    context.checkSelfPermission(LOCAL_NETWORK_PERMISSION) == PackageManager.PERMISSION_GRANTED -> LocalNetworkAccess.GRANTED
    else -> LocalNetworkAccess.MISSING
}

/** Whether `address` is reached without a router, as a public IPv6 address at home is. */
fun isOnSameNetwork(context: Context, address: InetAddress): Boolean {
    if (Build.VERSION.SDK_INT < GUARDED_SINCE) return false
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
    val routes = connectivity.getLinkProperties(connectivity.activeNetwork)?.routes.orEmpty()
    return routes.any { !it.hasGateway() && !it.isDefaultRoute && it.matches(address) }
}
