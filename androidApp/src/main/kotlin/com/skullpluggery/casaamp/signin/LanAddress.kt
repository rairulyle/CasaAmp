package com.skullpluggery.casaamp.signin

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

/* The sign-in page must be reachable from the home network only: never from a mobile network, a VPN
   or a public address, so only a private IPv4 address on Wi-Fi or Ethernet qualifies. */
fun lanAddressOf(onHomeNetwork: Boolean, addresses: List<InetAddress>): String? =
    if (onHomeNetwork) addresses.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }?.hostAddress else null

/** This device's address on the home network, or null if the active network is not one. */
fun lanAddress(context: Context): String? {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
    val network = connectivity.activeNetwork ?: return null
    val capabilities = connectivity.getNetworkCapabilities(network) ?: return null
    val onHomeNetwork = !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
        (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    val addresses = connectivity.getLinkProperties(network)?.linkAddresses.orEmpty().map { it.address }
    return lanAddressOf(onHomeNetwork, addresses)
}
