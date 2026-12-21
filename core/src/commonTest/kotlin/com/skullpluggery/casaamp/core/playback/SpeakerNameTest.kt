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
}
