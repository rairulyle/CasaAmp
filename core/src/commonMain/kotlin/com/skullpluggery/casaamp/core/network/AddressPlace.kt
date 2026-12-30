package com.skullpluggery.casaamp.core.network

/** Where an IP address is. An overlay is a private network laid over others by a VPN such as Tailscale. */
enum class AddressPlace { THIS_DEVICE, LOCAL_NETWORK, OVERLAY, INTERNET }

/* Tailscale's IPv6 addresses. Its IPv4 ones, and those of NetBird, are in 100.64.0.0/10; ZeroTier's are ordinary private ones. */
private val tailscalePrefix = listOf(0xfd7a, 0x115c, 0xa1e0)

/** Null for a name: it says nothing of where it leads, as any name server can answer with an address of the home or a VPN. */
fun placeOf(address: String): AddressPlace? {
    val bare = address.substringBefore('%')
    return if (':' in bare) placeOfIpv6(bare) else bare.ipv4Octets()?.let(::placeOfIpv4)
}

private fun String.ipv4Octets(): List<Int>? =
    split('.').takeIf { it.size == 4 }?.map { part -> part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null }

private fun placeOfIpv4(octets: List<Int>): AddressPlace {
    val (a, b) = octets
    return when {
        a == 127 -> AddressPlace.THIS_DEVICE
        a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254) -> AddressPlace.LOCAL_NETWORK
        a == 100 && b in 64..127 -> AddressPlace.OVERLAY
        else -> AddressPlace.INTERNET
    }
}

private fun placeOfIpv6(address: String): AddressPlace {
    if ('.' in address) return placeOf(address.substringAfterLast(':')) ?: AddressPlace.INTERNET
    val groups = address.split(':').map { it.toIntOrNull(16) ?: 0 }
    return when {
        groups.last() == 1 && groups.dropLast(1).all { it == 0 } -> AddressPlace.THIS_DEVICE
        groups.take(tailscalePrefix.size) == tailscalePrefix -> AddressPlace.OVERLAY
        groups.first() in 0xfc00..0xfdff || groups.first() in 0xfe80..0xfeff -> AddressPlace.LOCAL_NETWORK
        else -> AddressPlace.INTERNET
    }
}
