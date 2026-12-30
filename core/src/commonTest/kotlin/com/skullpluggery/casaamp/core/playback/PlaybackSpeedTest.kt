package com.skullpluggery.casaamp.core.playback

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackSpeedTest {
    @Test fun theSpeedInUseIsAlwaysAmongTheChoices() {
        assertEquals(listOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 3.0), speedChoices(1.0))
        assertEquals(listOf(0.75, 1.0, 1.25, 1.35, 1.5, 1.75, 2.0, 3.0), speedChoices(1.35))
    }
}
