package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ControlsFocusTest {
    @Test
    fun hiddenControlsFocusTheScreen() =
        assertEquals(ControlsFocus.Screen, controlsFocus(controlsVisible = false, hasTrack = true, panelOpen = false))

    @Test
    fun shownControlsFocusPlayOrTheSpeakerWithNothingPlaying() {
        assertEquals(ControlsFocus.FirstControl, controlsFocus(controlsVisible = true, hasTrack = true, panelOpen = false))
        assertEquals(ControlsFocus.Speaker, controlsFocus(controlsVisible = true, hasTrack = false, panelOpen = false))
    }

    @Test
    fun anOpenPanelKeepsItsFocus() {
        listOf(true, false).forEach { visible ->
            listOf(true, false).forEach { hasTrack ->
                assertNull(controlsFocus(controlsVisible = visible, hasTrack = hasTrack, panelOpen = true))
            }
        }
    }
}
