package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpeakerNameTest {
    @Test
    fun keepsTheTypedNameWithoutOuterSpaces() {
        assertEquals("Den Speaker", speakerNameOf("  Den Speaker "))
    }

    @Test
    fun anEmptyOrBlankNameIsNotAccepted() {
        assertNull(speakerNameOf(""))
        assertNull(speakerNameOf("   "))
    }

    @Test
    fun thisDeviceGoesByTheNameMusicAssistantShows() = assertEquals("Lounge", ownSpeakerName(shown = "Lounge", stored = "Den"))

    @Test
    fun untilMusicAssistantShowsItTheStoredNameCounts() {
        assertEquals("Den", ownSpeakerName(shown = null, stored = "Den"))
        assertEquals("Den", ownSpeakerName(shown = "", stored = "Den"))
    }
}
