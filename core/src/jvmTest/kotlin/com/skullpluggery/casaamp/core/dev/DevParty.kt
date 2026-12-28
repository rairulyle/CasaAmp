package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

internal const val PARTY = "party"

/* The Party plugin (providers/party) as far as a host's app asks it, and the link of helpers/guest_access.py. `player` is
   the speaker its settings name, null for the one that plays. */
class DevParty internal constructor(private val world: DevWorld, private val is210: Boolean, private val homeAddress: () -> String) {
    @Volatile var guestAccess = true

    @Volatile var player: String? = null

    @Volatile var externalUrl: String? = null

    @Volatile var remoteId: String? = null

    @Volatile var joinCode = "DEV234"

    internal fun url(): JsonElement = if (!guestAccess) JsonNull else JsonPrimitive(
        when {
            externalUrl != null -> "$externalUrl/?join=$joinCode"
            remoteId != null -> "https://app.music-assistant.io/?remote_id=$remoteId&join=$joinCode"
            else -> "${homeAddress()}/?join=$joinCode"
        },
    )

    /* From 2.11 it is told without guest access too. */
    internal fun playerId(): JsonPrimitive = if (is210 && !guestAccess) JsonNull else JsonPrimitive(player ?: world.partyQueue())

    /* The real server raises a KeyError for a key the settings do not have, which reaches a client as error 999. */
    internal fun setting(key: String): JsonElement = when (key) {
        "enable_guest_access" -> JsonPrimitive(guestAccess)
        else -> throw DevError(999, "Config key $key not found for provider $PARTY")
    }
}
