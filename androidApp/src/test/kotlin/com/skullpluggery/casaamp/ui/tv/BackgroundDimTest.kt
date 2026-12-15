package com.skullpluggery.casaamp.ui.tv

import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackgroundDimTest {
    @Test
    fun nowPlayingIsLighterThanBrowsing() {
        assertEquals(0.35f, backgroundDim(Destination.NowPlaying))
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Settings, null).forEach {
            assertEquals(0.7f, backgroundDim(it))
        }
    }

    @Test
    fun driftsOnlyOnNowPlayingWithArtworkAndNoPanel() {
        assertTrue(backgroundDrifts(Destination.NowPlaying, hasArtwork = true, panelOpen = false, motion = true))
        assertFalse(backgroundDrifts(Destination.NowPlaying, hasArtwork = false, panelOpen = false, motion = true))
        assertFalse(backgroundDrifts(Destination.NowPlaying, hasArtwork = true, panelOpen = true, motion = true))
        assertFalse(backgroundDrifts(Destination.NowPlaying, hasArtwork = true, panelOpen = false, motion = false))
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Settings, null).forEach {
            assertFalse(backgroundDrifts(it, hasArtwork = true, panelOpen = false, motion = true))
        }
    }
}
