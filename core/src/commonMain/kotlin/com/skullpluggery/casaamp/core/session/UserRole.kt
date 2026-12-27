package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.api.MaClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal suspend fun MaClient.userRole(): String? =
    ((call("auth/me") as? JsonObject)?.get("role") as? JsonPrimitive)?.contentOrNull
