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

    @Test fun musicIsNeither() = assertNull(episode.copy(mediaType = MediaType.TRACK).listened)
}
