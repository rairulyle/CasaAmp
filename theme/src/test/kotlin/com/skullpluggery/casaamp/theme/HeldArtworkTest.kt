package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HeldArtworkTest {
    private val side = CoverFade(FadeShape.SIDE)
    private val centred = CoverFade(FadeShape.CENTRED)

    @Test
    fun aNewTrackHoldsTheLastCoverOfTheSameArrangement() {
        val held = mapOf<CoverFade?, Held<String>>(side to Held("track-1", "side-1"))
        assertEquals("side-1", heldPlaceholder(held, "track-2", side, lastFade = side))
    }

    @Test
    fun switchingArrangementBackHoldsItsCoverOfTheSameTrack() {
        val held = mapOf<CoverFade?, Held<String>>(side to Held("track-1", "side-1"), centred to Held("track-1", "centred-1"))
        assertEquals("side-1", heldPlaceholder(held, "track-1", side, lastFade = centred))
    }

    @Test
    fun anotherTracksCoverIsNeverHeldAcrossAnArrangementChange() {
        val held = mapOf<CoverFade?, Held<String>>(side to Held("track-1", "side-1"), centred to Held("track-2", "centred-2"))
        assertNull(heldPlaceholder(held, "track-2", side, lastFade = centred))
    }

    @Test
    fun anArrangementNeverShownHoldsNothing() {
        val held = mapOf<CoverFade?, Held<String>>(side to Held("track-1", "side-1"))
        assertNull(heldPlaceholder(held, "track-1", centred, lastFade = side))
    }

    @Test
    fun onlyASuccessForTheImageAskedForNowCounts() {
        assertEquals(true, successFor(loaded = "hero-2", asked = "hero-2"))
        assertEquals(false, successFor(loaded = "hero-1", asked = "hero-2"))
        assertEquals(false, successFor(loaded = null, asked = "hero-2"))
    }
}
