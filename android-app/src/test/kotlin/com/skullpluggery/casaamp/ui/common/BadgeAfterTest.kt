package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.audio.QualityTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BadgeAfterTest {
    @Test fun theBadgeOnlyFollowsWords() {
        listOf("", " ").forEach { assertNull(badgeAfter(it, QualityTier.HI_RES)) }
        assertEquals(QualityTier.LOSSLESS, badgeAfter("The Example Band", QualityTier.LOSSLESS))
        assertNull(badgeAfter("The Example Band", null))
    }
}
