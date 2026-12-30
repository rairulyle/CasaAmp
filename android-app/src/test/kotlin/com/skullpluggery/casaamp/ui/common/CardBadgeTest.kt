package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.QualityTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardBadgeTest {
    @Test fun onlyHomesCardsSayNothingOfTheQuality() {
        assertFalse(CardPlace.HOME.showsQuality)
        assertTrue(CardPlace.LIST.showsQuality)
    }

    @Test fun theBadgeNeverStandsOnALineOfItsOwn() {
        assertNull(cardBadge(QualityTier.HI_RES, details = "", hasSource = false))
        assertEquals(QualityTier.HI_RES, cardBadge(QualityTier.HI_RES, details = "The Example Band", hasSource = false))
        assertEquals(QualityTier.LOSSLESS, cardBadge(QualityTier.LOSSLESS, details = "", hasSource = true))
        assertNull(cardBadge(null, details = "The Example Band", hasSource = true))
    }
}
