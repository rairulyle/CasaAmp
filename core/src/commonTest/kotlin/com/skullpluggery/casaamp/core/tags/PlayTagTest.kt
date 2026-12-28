package com.skullpluggery.casaamp.core.tags

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayTagTest {
    private fun assertRefused(vararg texts: String) = texts.forEach { assertNull(decodePlayTag(it), it) }

    @Test fun whatIsWrittenIsReadBack() {
        listOf(
            PlayTag(item = "library://album/12"),
            PlayTag(speaker = "RINCON_347E5C0A1B2C01400"),
            PlayTag(item = "spotify--aB3x://playlist/37i9dQZF1DX", speaker = "media_player.kitchen", volume = 30),
            PlayTag(item = "filesystem_local--x9://album/Björk/50% & more = 1+1?#", speaker = "uuid:a1/b&c=d", volume = 1),
            PlayTag(item = "radio_playlist://playlist/library://album/21"),
        ).forEach { assertEquals(it, decodePlayTag(encodePlayTag(it)!!)) }
    }

    @Test fun aTagIsShortAndHoldsNothingElse() =
        assertEquals("casaamp://tag?item=library://album/12&speaker=kitchen&volume=30", encodePlayTag(PlayTag("library://album/12", "kitchen", 30)))

    @Test fun otherWritersMayEscapeMore() =
        assertEquals(PlayTag(item = "library://album/12"), decodePlayTag("casaamp://tag?item=library%3A%2F%2Falbum%2F12"))

    @Test fun aTagNeedsAnItemOrASpeaker() {
        assertNull(encodePlayTag(PlayTag()))
        assertNull(encodePlayTag(PlayTag(volume = 20)))
        assertRefused("", "casaamp://tag", "casaamp://tag?", "casaamp://tag?volume=20", "casaamp://tag?item=", "casaamp://tag?speaker=")
    }

    @Test fun onlyAlbumsAndPlaylistsAreItems() {
        assertRefused(
            "casaamp://tag?item=library://track/1",
            "casaamp://tag?item=https://music.example.com/a.mp3",
            "casaamp://tag?item=http://album/a.mp3",
            "casaamp://tag?item=HTTPS://playlist/a.m3u",
            "casaamp://tag?item=rtsp://album/x",
            "casaamp://tag?item=file://album/x",
            "casaamp://tag?item=/etc/passwd",
            "casaamp://tag?item=library://album/",
            "casaamp://tag?item=filesystem_local://album/a/../../secret",
            "casaamp://tag?item=library://album/1%0A2",
        )
        assertNull(encodePlayTag(PlayTag(item = "library://artist/3")))
    }

    @Test fun badSpeakersAreRefused() =
        assertRefused("casaamp://tag?speaker=%20", "casaamp://tag?speaker=a%00b", "casaamp://tag?speaker=a%20b", "casaamp://tag?speaker=${"a".repeat(129)}")

    @Test fun oversizedTagsAreRefused() {
        assertRefused("casaamp://tag?item=library://album/${"1".repeat(600)}", "casaamp://tag?item=library://album/${"1".repeat(100_000)}")
        assertNull(encodePlayTag(PlayTag(item = "library://album/${"é".repeat(400)}")))
    }

    @Test fun unknownRepeatedAndBrokenPartsAreRefused() = assertRefused(
        "casaamp://tag?item=library://album/1&server=https://music.example.com",
        "casaamp://tag?item=library://album/1&token=abc",
        "casaamp://tag?speaker=a&speaker=b",
        "casaamp://tag?speaker=a&",
        "casaamp://tag?speaker=%zz",
        "casaamp://tag?speaker=%4",
        "casaamp://tag?item=library://album/%FF",
        "casaamp://other?speaker=a",
        "other://tag?speaker=a",
        "https://music.example.com/tag?speaker=a",
    )

    @Test fun aVolumeIsLoweredToWhatATagMaySet() {
        assertEquals(TAG_MAX_VOLUME, decodePlayTag("casaamp://tag?speaker=a&volume=100")?.volume)
        assertEquals(TAG_MAX_VOLUME, decodePlayTag(encodePlayTag(PlayTag(speaker = "a", volume = 90))!!)?.volume)
        assertEquals(TAG_MAX_VOLUME, decodePlayTag("casaamp://tag?speaker=a&volume=60")?.volume)
    }

    @Test fun aVolumeThatIsNoneIsRefused() =
        assertRefused(*listOf("0", "-5", "101", "99999999999", "loud", "", "3.5").map { "casaamp://tag?speaker=a&volume=$it" }.toTypedArray())
}
