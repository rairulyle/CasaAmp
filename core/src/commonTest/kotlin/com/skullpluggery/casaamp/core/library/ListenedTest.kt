package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ListenedTest {
    private val episode = MediaItem(itemId = "1", mediaType = MediaType.PODCAST_EPISODE)

    @Test fun anItemIsNewPartlyOrFullyPlayed() {
        assertEquals(Listened.New, episode.listened)
        assertEquals(Listened.New, episode.copy(fullyPlayed = false, resumePositionMs = 0).listened)
        assertEquals(Listened.Partly(754), episode.copy(fullyPlayed = false, resumePositionMs = 754_000).listened)
        assertEquals(Listened.Partly(754), episode.copy(resumePositionMs = 754_900).listened)
        assertEquals(Listened.Played, episode.copy(fullyPlayed = true, resumePositionMs = 754_000).listened)
    }

    @Test fun onlyWhatWouldChangeCanBeMarked() {
        fun marks(listened: Listened?, item: MediaItem = episode, isOn: Boolean = false) = playedMarksFor(item, listened, isOn)
        assertEquals(listOf(PlayedMark.PLAYED), marks(Listened.New))
        assertEquals(listOf(PlayedMark.PLAYED, PlayedMark.UNPLAYED), marks(Listened.Partly(9)))
        assertEquals(listOf(PlayedMark.UNPLAYED), marks(Listened.Played, episode.copy(mediaType = MediaType.AUDIOBOOK)))
        assertEquals(emptyList(), marks(Listened.Partly(9), isOn = true))
        listOf(MediaType.PODCAST, MediaType.TRACK).forEach { assertEquals(emptyList(), marks(Listened.New, episode.copy(mediaType = it))) }
    }

    @Test fun musicIsNeither() = assertNull(episode.copy(mediaType = MediaType.TRACK).listened)
}
