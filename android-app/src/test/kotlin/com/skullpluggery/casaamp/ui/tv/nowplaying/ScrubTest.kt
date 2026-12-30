package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScrubTest {
    @Test fun standsUnderTheFingerThenWaitsForThePlayer() {
        val scrub = Scrub()
        scrub.hold(0.25)
        scrub.move(0.5)
        assertTrue(scrub.held)
        assertEquals(0.75, scrub.place)
        assertEquals(0.75, scrub.letGo())
        assertFalse(scrub.held)
        assertEquals(0.75, scrub.place)
        scrub.answered()
        assertNull(scrub.place)
    }

    @Test fun aDragCutShortFollowsTheMusicAgainAndAsksForNothing() {
        val scrub = Scrub()
        scrub.hold(0.25)
        scrub.drop()
        assertNull(scrub.place)
        assertNull(scrub.letGo())
        assertNull(scrub.asked)
    }

    @Test fun theBarGoingAwayDoesNotForgetWhatWasAsked() {
        val scrub = Scrub()
        scrub.goTo(0.5)
        scrub.drop()
        assertEquals(0.5, scrub.asked)
    }

    @Test fun staysWithinTheTrack() {
        val scrub = Scrub()
        scrub.hold(0.9)
        scrub.move(3.0)
        assertEquals(1.0, scrub.letGo())
        assertEquals(0.0, scrub.goTo(-0.2))
    }
}
