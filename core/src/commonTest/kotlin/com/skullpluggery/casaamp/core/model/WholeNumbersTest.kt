package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.SerializationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private fun track(id: String, duration: String?) =
    """{"item_id":"$id","provider":"library","name":"Paper Lanterns","media_type":"track"${duration?.let { ",\"duration\":$it" }.orEmpty()}}"""

class WholeNumbersTest {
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

    @Test fun everyWholeNumberFieldTakesAnyJsonNumber() {
        val format = maJson.decodeFromString<AudioFormat>("""{"content_type":"flac","sample_rate":44100.0,"bit_depth":24.0,"channels":2.0,"bit_rate":1411.2}""")
        assertEquals(AudioFormat("flac", 44100, 24, 2, bitRate = 1411), format)
        assertEquals(88200, maJson.decodeFromString<AudioFormat>("""{"sample_rate":8.82E4}""").sampleRate)
        val album = maJson.decodeFromString<MediaItem>("""{"item_id":"a","year":2021.0,"track_number":3.0,"disc_number":1.0}""")
        assertEquals(Triple(2021, 3, 1), Triple(album.year, album.trackNumber, album.discNumber))
        val queue = maJson.decodeFromString<PlayerQueue>("""{"queue_id":"q","items":14.0,"current_index":3.0}""")
        assertEquals(14 to 3, queue.itemCount to queue.currentIndex)
        assertEquals(42, maJson.decodeFromString<Player>("""{"player_id":"p","volume_level":42.4}""").volumeLevel)
        assertEquals(65, maJson.decodeFromString<ServerInfo>("""{"server_id":"s","server_version":"2.10.16","schema_version":65.0}""").schemaVersion)
    }

    @Test fun aListedQobuzRateKeepsItsMapping() {
        val item = """{"item_id":"1","provider_mappings":[{"item_id":"q1","provider_domain":"qobuz","provider_instance":"qobuz--q",""" +
            """"audio_format":{"content_type":"flac","sample_rate":44100.0,"bit_depth":16}}]}"""
        assertEquals(44100, maJson.decodeFromString<MediaItem>(item).providerMappings.single().audioFormat?.sampleRate)
    }

    @Test fun aMalformedNumberIsASerializationErrorNotACrash() {
        listOf("\"fast\"", "\"NaN\"", "{}", "[]", "true").forEach { bad ->
            assertFailsWith<SerializationException>(bad) { maJson.decodeFromString<MediaItem>("""{"item_id":"1","year":$bad}""") }
            assertFailsWith<SerializationException>(bad) { maJson.decodeFromString<AudioFormat>("""{"sample_rate":$bad}""") }
        }
        val list = maJson.parseToJsonElement("""[{"item_id":"1","track_number":"first"},{"item_id":"2","track_number":2.0}]""")
        assertEquals(listOf("2"), decodeList<MediaItem>(list).map { it.itemId })
    }
}
