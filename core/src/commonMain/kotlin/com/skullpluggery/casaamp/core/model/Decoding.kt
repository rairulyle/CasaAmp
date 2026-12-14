package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement

inline fun <reified T> decodeList(element: JsonElement?): List<T> =
    (element as? JsonArray).orEmpty().mapNotNull { runCatching { maJson.decodeFromJsonElement<T>(it) }.getOrNull() }
