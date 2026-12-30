package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal const val GUEST_ROLE = "guest"

internal const val CONFIGURE_PLAYERS = "config.players.write"
internal const val CONFIGURE_SERVER = "config.core.write"
internal const val CONTROL_QUEUES = "queues.control"
internal const val MANAGE_LIBRARY = "library.manage"
private const val EVERY_SCOPE = "*"

/* Without `scopes` it is not known what the account may do, so the server decides. */
internal fun grants(scopes: Set<String>?, scope: String): Boolean = scopes == null || EVERY_SCOPE in scopes || scope in scopes

internal suspend fun MaClient.userRole(): String? =
    ((call("auth/me") as? JsonObject)?.get("role") as? JsonPrimitive)?.contentOrNull

/* From 2.11 a role can be one an admin made up, so only the server's own table says what it grants. Null where it does not tell. */
internal suspend fun MaClient.grantedScopes(role: String?): Set<String>? = attempt {
    ((call("auth/scopes") as? JsonObject)?.get(role) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet()
}
