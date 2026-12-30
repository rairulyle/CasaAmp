package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.queues.CROSSFADE_DURATION
import com.skullpluggery.casaamp.core.queues.VOLUME_NORMALIZATION
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

private const val CROSSFADE_MODE = "crossfade_mode"
private const val FOLLOWS_DEFAULT = "global"

/** What the server does to the sound of a speaker's queue. `normalizes` is null where the server does not tell. */
data class SoundSettings(val normalizes: Boolean?, val crossfade: CrossfadeLength)

sealed interface CrossfadeLength {
    /** The server fits each crossfade to its two tracks. */
    data object Smart : CrossfadeLength

    /** The same length for every speaker. */
    data class Fixed(val seconds: Int, val range: IntRange) : CrossfadeLength {
        fun stepped(longer: Boolean) = copy(seconds = (seconds + if (longer) 1 else -1).coerceIn(range))
    }

    /** Not told, or not this account's to change. */
    data object Unknown : CrossfadeLength
}

internal fun soundSettingsOf(queue: JsonObject, defaults: JsonObject?, mayChangeLength: Boolean): SoundSettings {
    val chosen = { key: String -> queue.setting(key)?.takeUnless { it == FOLLOWS_DEFAULT } ?: defaults?.setting(key) }
    return SoundSettings(
        normalizes = chosen(VOLUME_NORMALIZATION)?.let { it != "disabled" },
        crossfade = when (chosen(CROSSFADE_MODE)) {
            "smart_crossfade" -> CrossfadeLength.Smart
            "standard_crossfade" -> defaults?.takeIf { mayChangeLength }?.let(::fixedLengthOf) ?: CrossfadeLength.Unknown
            else -> CrossfadeLength.Unknown
        },
    )
}

private fun fixedLengthOf(defaults: JsonObject): CrossfadeLength.Fixed? {
    val limits = (defaults.entry(CROSSFADE_DURATION)?.get("range") as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
    val seconds = defaults.setting(CROSSFADE_DURATION)?.toIntOrNull()
    return if (seconds == null || limits?.size != 2) null else CrossfadeLength.Fixed(seconds, limits[0]..limits[1])
}

private fun JsonObject.entry(key: String): JsonObject? = (this["values"] as? JsonObject)?.get(key) as? JsonObject

private fun JsonObject.setting(key: String): String? = entry(key)?.let { it.text("value") ?: it.text("default_value") }
