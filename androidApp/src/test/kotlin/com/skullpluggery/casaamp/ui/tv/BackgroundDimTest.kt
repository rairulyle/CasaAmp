package com.skullpluggery.casaamp.ui.tv

import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackgroundDimTest {
    @Test
    fun nowPlayingIsLighterThanBrowsing() {
        assertFalse(backdropBrowsing(Destination.NowPlaying))
        listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Settings, null).forEach {
            assertTrue(backdropBrowsing(it))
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
