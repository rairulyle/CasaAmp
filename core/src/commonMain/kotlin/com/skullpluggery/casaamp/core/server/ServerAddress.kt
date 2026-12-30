package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.network.AddressPlace
import com.skullpluggery.casaamp.core.network.placeOf

@ConsistentCopyVisibility
data class ServerAddress private constructor(val baseUrl: String) {
    val isSecure: Boolean get() = baseUrl.startsWith("https://")
    val wsUrl: String get() = socketUrl("/ws")
    val sendspinUrl: String get() = socketUrl("/sendspin")

    internal val authority: String get() = baseUrl.substringAfter("://")

    /** Its name or IP address alone. */
    val host: String get() = authority.substringBefore(':')

    /** Where an encrypted connection to this address goes; null without encryption. */
    val tlsEndpoint: String?
        get() = if (isSecure) authority.let { if (':' in it) it else "$it:443" } else null

    /* A server's id is public: without encryption any host on the network can repeat it and be handed the token. */
    fun needsConsentToMoveTo(other: ServerAddress): Boolean = isSecure && !other.isSecure

    private fun socketUrl(path: String) = "ws" + baseUrl.removePrefix("http") + path

    companion object {
        private val supportedSchemes = setOf("http", "https")
        private val authorityPattern = Regex("([a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)(?::([0-9]{1,5}))?")

        fun parse(input: String): ServerAddress? {
            val trimmed = input.trim()
            val explicitScheme = trimmed.substringBefore("://", "").lowercase().ifEmpty { null }
            val authority = trimmed.substringAfter("://").takeWhile { it !in "/?#" }.lowercase()
            val (host, port) = authorityPattern.matchEntire(authority)?.destructured ?: return null
            if (port.isNotEmpty() && port.toInt() !in 1..65535) return null
            if (explicitScheme == null && host in supportedSchemes) return null
            val scheme = explicitScheme ?: if (host.isLocal()) "http" else "https"
            return if (scheme in supportedSchemes) ServerAddress("$scheme://$authority") else null
        }

        private fun String.isLocal() = this == "localhost" || '.' !in this || endsWith(".local") || placeOf(this) in privatePlaces

        private val privatePlaces = setOf(AddressPlace.THIS_DEVICE, AddressPlace.LOCAL_NETWORK)
    }
}
