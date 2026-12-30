package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SoundSettingsTest {
    private fun config(vararg values: Pair<String, String?>) = maJson.parseToJsonElement(
        """{"values":{${values.joinToString(",") { (key, value) -> """"$key":{"key":"$key","default_value":"global","value":${value?.let { "\"$it\"" }}}""" }}}}""",
    ).jsonObject

    private fun defaults(normalization: String = "enabled", mode: String = "standard_crossfade", seconds: Int? = 5) = maJson.parseToJsonElement(
        """{"values":{"volume_normalization":{"value":"$normalization"},"crossfade_mode":{"value":null,"default_value":"$mode"},
            "crossfade_duration":{"value":$seconds,"default_value":8,"range":[1,15]}}}""",
    ).jsonObject

    @Test fun aQueueFollowsTheServersOwnSettingUntilItHasOne() {
        val follows = config("volume_normalization" to "global", "crossfade_mode" to null)
        assertEquals(SoundSettings(true, CrossfadeLength.Fixed(5, 1..15)), soundSettingsOf(follows, defaults(), mayChangeLength = true))
        assertEquals(SoundSettings(false, CrossfadeLength.Smart), soundSettingsOf(follows, defaults("disabled", "smart_crossfade"), mayChangeLength = true))
        val own = config("volume_normalization" to "disabled", "crossfade_mode" to "smart_crossfade")
        assertEquals(SoundSettings(false, CrossfadeLength.Smart), soundSettingsOf(own, defaults(), mayChangeLength = true))
    }

    @Test fun theLengthIsLeftOutWhereItCannotBeChanged() {
        val own = config("volume_normalization" to "enabled", "crossfade_mode" to "standard_crossfade")
        assertEquals(SoundSettings(true, CrossfadeLength.Unknown), soundSettingsOf(own, defaults(), mayChangeLength = false))
        assertEquals(SoundSettings(true, CrossfadeLength.Unknown), soundSettingsOf(own, defaults = null, mayChangeLength = true))
    }

    @Test fun whatTheServerDoesNotTellIsNotGuessed() = assertNull(soundSettingsOf(config("volume_normalization" to "global"), defaults = null, mayChangeLength = true).normalizes)

    @Test fun theLengthStaysWithinTheServersLimits() {
        assertEquals(9, CrossfadeLength.Fixed(8, 1..15).stepped(longer = true).seconds)
        assertEquals(15, CrossfadeLength.Fixed(15, 1..15).stepped(longer = true).seconds)
        assertEquals(1, CrossfadeLength.Fixed(1, 1..15).stepped(longer = false).seconds)
    }

    @Test fun anUnsetLengthIsTheServersDefault() =
        assertEquals(CrossfadeLength.Fixed(8, 1..15), soundSettingsOf(config("crossfade_mode" to "standard_crossfade"), defaults(seconds = null), mayChangeLength = true).crossfade)
}
