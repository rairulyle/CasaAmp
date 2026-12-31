package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class LookWordsTest {
    private fun LookWords.english() = EnglishStrings.get(name) to description?.let { EnglishStrings.get(it) }

    @Test
    fun aLookSaysHowItDiffersWhereThereIsAChoice() {
        assertEquals(listOf("Cover" to "The artwork, large", "Vinyl" to "A spinning record"), NowPlayingLook.entries.map { it.words.english() })
        assertEquals(
            listOf(
                "Classic" to "The lines glide up together",
                "Cascade" to "Each line follows the one above",
                "Spotlight" to "Only this line and the next",
                "Bounce" to "Each new line gives a small hop",
            ),
            LyricsLook.entries.map { it.words.english() },
        )
        assertEquals(listOf("Dynamic" to "From the artwork", "OLED black" to "Pure black background"), ColorSource.entries.map { it.words.english() })
        assertEquals(listOf("Standard" to null), HomeLook.entries.map { it.words.english() })
        assertEquals(listOf("Standard" to null), LibraryLook.entries.map { it.words.english() })
    }

    @Test
    fun theButtonsTimesAreNamedAsTheyAre() =
        assertEquals(listOf("3 seconds", "10 seconds", "30 seconds", "Never"), ControlsStay.entries.map { it.words.english().first })

    @Test
    fun aStreamFormatSaysWhatItSends() {
        assertEquals(
            listOf(
                "Lossless" to "FLAC or PCM, to suit the audio output",
                "Automatic" to "Lossless, or Opus where data is metered",
                "Opus" to "Lossy, always 16-bit, least data",
                "FLAC" to "Lossless, compressed",
                "PCM" to "Lossless, uncompressed, most data",
            ),
            StreamFormat.entries.map { it.words.english() },
        )
    }
}
