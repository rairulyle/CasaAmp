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
    fun driftsOnlyOnNowPlayingWithNoPanel() {
        assertTrue(backgroundDrifts(Destination.NowPlaying, panelOpen = false))
        assertFalse(backgroundDrifts(Destination.NowPlaying, panelOpen = true))
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Settings, null).forEach {
            assertFalse(backgroundDrifts(it, panelOpen = false))
        }
    }
}
