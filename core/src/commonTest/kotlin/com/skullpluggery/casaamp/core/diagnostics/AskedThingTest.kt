package com.skullpluggery.casaamp.core.diagnostics

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AskedThingTest {
    private fun asked(vararg uris: String, option: String = "replace", start: String? = null) = askedThingOf(
        "player_queues/play_media",
        buildJsonObject {
            put("queue_id", "ma-den")
            put("media", uris.singleOrNull()?.let(::JsonPrimitive) ?: JsonArray(uris.map(::JsonPrimitive)))
            put("option", option)
            start?.let { put("start_item", it) }
        },
    )

    @Test
    fun aThingIsToldByItsKindAndWhereItIsFrom() = assertEquals(
        listOf(
            "playlist from spotify, replace",
            "album from the library, replace, starting at one of its items",
            "2 of kind track from filesystem_smb and the library, next",
            "endless mix of artist from the library, replace",
            "radio from radiobrowser, play",
        ),
        listOf(
            asked("spotify--x7Kq2://playlist/37i9dQZF1DXcBWIGoYBM5M"),
            asked("library://album/12", start = "library://track/99"),
            asked("library://track/1", "filesystem_smb--q://track/Wren/Harbour Song.flac", option = "next"),
            asked("radio_playlist://playlist/library://artist/5"),
            asked("radiobrowser://radio/abc", option = "play"),
        ),
    )

    @Test
    fun nothingElseOfAnAddressIsKept() = assertEquals("item from https, replace", asked("https://music.example.com/wren/secret.mp3"))

    @Test
    fun otherCommandsNameWhatIsKnown() {
        assertEquals("the queue as it was", askedThingOf("players/cmd/play", null))
        assertNull(askedThingOf("player_queues/next", null))
    }
}
