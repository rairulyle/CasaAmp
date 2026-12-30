package com.skullpluggery.casaamp.ui.tv.nowplaying

import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArmSeekTest {
    private val asked = mutableListOf<Int>()
    private val scrub = Scrub()
    private val arm = ArmSeek(200, scrub) { asked += it }

    @Test fun aDragSeeksOnceWhereItEnds() {
        listOf(0.1f, 0.3f, 0.6f, 0.5f).forEach(arm::hold)
        assertTrue(asked.isEmpty() && scrub.held)
        assertEquals(0.5, scrub.place)
        arm.letGo()
        assertEquals(listOf(100), asked)
        assertEquals(0.5, scrub.place, "it stands there until the player has gone")
    }

    @Test fun oneThatIsDroppedSeeksNowhere() {
        arm.hold(0.4f)
        arm.drop()
        arm.letGo()
        assertTrue(asked.isEmpty())
        assertNull(scrub.place)
    }

    @Test fun theVeryEndLeavesASecond() {
        arm.hold(1f)
        arm.letGo()
        assertEquals(listOf(199), asked)
    }

    @Test fun thereIsNoArmToDragWhereNothingCanBeSought() {
        assertEquals(200, previewNowPlaying.copy(duration = 200, canSeek = true).soughtSeconds())
        assertNull(previewNowPlaying.copy(duration = null, canSeek = true).soughtSeconds())
        assertNull(previewNowPlaying.copy(duration = 0, canSeek = true).soughtSeconds())
        assertNull(previewNowPlaying.copy(duration = 200, canSeek = false).soughtSeconds())
    }
}
