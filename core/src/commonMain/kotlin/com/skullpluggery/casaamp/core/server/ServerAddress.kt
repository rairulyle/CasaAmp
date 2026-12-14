package com.skullpluggery.casaamp.core.server

@ConsistentCopyVisibility
data class ServerAddress private constructor(val baseUrl: String) {
    val wsUrl: String get() = socketUrl("/ws")
    val sendspinUrl: String get() = socketUrl("/sendspin")

    private fun socketUrl(path: String) = "ws" + baseUrl.removePrefix("http") + path

    companion object {
        private val supportedSchemes = setOf("http", "https")

        fun parse(input: String): ServerAddress? {
            val trimmed = input.trim()
            val explicitScheme = trimmed.substringBefore("://", "").lowercase().ifEmpty { null }
            val authority = trimmed.substringAfter("://").takeWhile { it !in "/?#" }.lowercase()
            val host = authority.substringBefore(':')
            if (host.isEmpty() || authority.any(Char::isWhitespace)) return null
            val scheme = explicitScheme ?: if (host == "localhost" || host.isIpv4()) "http" else "https"
            return if (scheme in supportedSchemes) ServerAddress("$scheme://$authority") else null
        }

        private fun String.isIpv4() =
            split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 } }
    }
}
