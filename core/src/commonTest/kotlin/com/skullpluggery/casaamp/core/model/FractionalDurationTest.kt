package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.maJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun track(id: String, duration: String?) =
    """{"item_id":"$id","provider":"library","name":"Paper Lanterns","media_type":"track"${duration?.let { ",\"duration\":$it" }.orEmpty()}}"""

class FractionalDurationTest {
    @Test fun aTrackDecodesWhateverNumberItsDurationIs() {
        assertEquals(215, maJson.decodeFromString<MediaItem>(track("1", "215.4")).duration)
        assertEquals(216, maJson.decodeFromString<MediaItem>(track("1", "215.6")).duration)
        assertEquals(215, maJson.decodeFromString<MediaItem>(track("1", "215.0")).duration)
        assertEquals(215, maJson.decodeFromString<MediaItem>(track("1", "215")).duration)
        assertEquals(0, maJson.decodeFromString<MediaItem>(track("1", "null")).duration)
        assertEquals(0, maJson.decodeFromString<MediaItem>(track("1", null)).duration)
    }

    @Test fun aListKeepsEveryTrackWithAFractionalDuration() {
        val list = maJson.parseToJsonElement(
            listOf("215.4", "215.0", "215", "null", null).mapIndexed { i, d -> track("$i", d) }.joinToString(",", "[", "]"),
        )
        assertEquals(listOf("0", "1", "2", "3", "4"), decodeList<MediaItem>(list).map { it.itemId })
    }

    @Test fun aQueueWhoseCurrentItemHasAFractionalDurationDecodes() {
        val json = """
            {"queue_id":"q1","current_item":{"queue_item_id":"qi1","queue_id":"q1","name":"Paper Lanterns","duration":187.52,
             "media_item":${track("7", "187.52")}}}
        """
        val queues = decodeList<PlayerQueue>(maJson.parseToJsonElement("[$json]"))
        assertEquals(188, queues.single().currentItem?.duration)
        assertEquals(188, queues.single().currentItem?.mediaItem?.duration)
        val noDuration = maJson.decodeFromString<QueueItem>("""{"queue_item_id":"qi2","queue_id":"q1","duration":null}""")
        assertNull(noDuration.duration)
    }

    @Test fun aPlayerWhoseCurrentMediaHasAFractionalDurationDecodes() {
        val json = """{"player_id":"den","name":"Den","current_media":{"uri":"library://track/7","duration":187.5}}"""
        val players = decodeList<Player>(maJson.parseToJsonElement("[$json]"))
        assertEquals(188, players.single().currentMedia?.duration)
        assertNull(maJson.decodeFromString<PlayerMedia>("""{"uri":"x"}""").duration)
    }
}
