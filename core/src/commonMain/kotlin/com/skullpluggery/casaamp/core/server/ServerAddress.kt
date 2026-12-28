package com.skullpluggery.casaamp.core.server

@ConsistentCopyVisibility
data class ServerAddress private constructor(val baseUrl: String) {
    val isSecure: Boolean get() = baseUrl.startsWith("https://")
    val wsUrl: String get() = socketUrl("/ws")
    val sendspinUrl: String get() = socketUrl("/sendspin")

    /** Where an encrypted connection to this address goes; null without encryption. */
    val tlsEndpoint: String?
        get() = if (isSecure) baseUrl.removePrefix("https://").let { if (':' in it) it else "$it:443" } else null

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

        private fun String.isLocal() =
            this == "localhost" || '.' !in this || endsWith(".local") || ipv4Octets()?.isPrivate() == true

        private fun String.ipv4Octets(): List<Int>? =
            split('.').takeIf { it.size == 4 }?.map { part -> part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null }

        private fun List<Int>.isPrivate(): Boolean {
            val (a, b) = this
            return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }
    }
}
