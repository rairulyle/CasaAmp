package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.maJson

data class DiscoveredServer(val serverId: String, val name: String, val baseUrl: String, val version: String?)

const val MAX_SERVER_NAME_LENGTH = 48
const val MAX_SERVER_VERSION_LENGTH = 24
private const val MAX_SERVER_ID_LENGTH = 64

private val hostPattern = Regex("[A-Za-z0-9.-]+")
private val whitespace = Regex("\\s+")

/* Anyone on the network can announce anything: the text is shown to the user, so control and
   formatting characters (such as right-to-left overrides) go and the length is capped. */
private fun cleanText(raw: String?, maxLength: Int): String? {
    val visible = raw.orEmpty()
        .map { if (it.isISOControl() || it.category == CharCategory.FORMAT) ' ' else it }
        .joinToString("")
        .replace(whitespace, " ")
        .trim()
    val capped = visible.take(maxLength).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
    return capped.trim().ifEmpty { null }
}

/* The address comes from where the announcement was seen, never from its base_url, which may name a host only the server's own network knows. */
fun discoveredServerOf(host: String, port: Int, properties: Map<String, String>): DiscoveredServer? {
    if (!hostPattern.matches(host) || port !in 1..65535) return null
    val baseUrl = ServerAddress.parse("http://$host:$port")?.baseUrl?.takeIf { it == "http://${host.lowercase()}:$port" } ?: return null
    val serverId = cleanText(properties["server_id"], MAX_SERVER_ID_LENGTH) ?: return null
    return DiscoveredServer(
        serverId = serverId,
        name = cleanText(properties["name"], MAX_SERVER_NAME_LENGTH) ?: host,
        baseUrl = baseUrl,
        version = cleanText(properties["server_version"], MAX_SERVER_VERSION_LENGTH),
    )
}

fun infoConfirms(infoBody: String, server: DiscoveredServer): Boolean = runCatching {
    maJson.decodeFromString(ServerInfo.serializer(), infoBody).serverId == server.serverId
}.getOrDefault(false)
