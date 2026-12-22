package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.HERO_COLLAPSED_CONTENT_TOP
import com.skullpluggery.casaamp.theme.HERO_CONTENT_TOP
import com.skullpluggery.casaamp.ui.common.collapseGoal
import com.skullpluggery.casaamp.ui.common.leadShown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeroCollapseTest {
    @Test
    fun theLeadLeavesAsTheFirstItemScrollsUp() {
        assertEquals(1f, leadShown(firstItemAt = 0, lead = 200))
        assertEquals(0.25f, leadShown(firstItemAt = -150, lead = 200))
        assertEquals(0f, leadShown(firstItemAt = -300, lead = 200))
        assertEquals(0f, leadShown(firstItemAt = null, lead = 200))
    }

    @Test
    fun aListWithoutALeadNeverCollapsesAnything() {
        assertEquals(1f, leadShown(firstItemAt = -300, lead = 0))
        assertEquals(1f, leadShown(firstItemAt = null, lead = 0))
    }

    @Test
    fun theHeroIsExpandedAtTheTopAndCollapsedOnceTheLeadIsGone() {
        assertEquals(0f, collapseGoal(leadShown = 1f))
        assertEquals(1f, collapseGoal(leadShown = 0f))
    }

    @Test
    fun theTwoTextsNeverShowTogether() {
        assertEquals(1f, expandedTextAlpha(leadShown = 1f, collapsed = 0f))
        assertEquals(1f, compactTextAlpha(collapsed = 1f))
        (0..20).map { it / 20f }.forEach { collapsed ->
            assertEquals(0f, expandedTextAlpha(leadShown = 1f, collapsed) * compactTextAlpha(collapsed), "at $collapsed")
        }
    }

    @Test
    fun theTextEndsWhereTheArtworkHasFaded() {
        val heights = heroHeights(screenHeight = 540.dp, barHeight = 91.dp)
        assertEquals(540f * HERO_CONTENT_TOP, 91 + heights.expanded.value, 1e-3f)
        assertEquals(540f * HERO_COLLAPSED_CONTENT_TOP, 91 + heights.compact.value, 1e-3f)
    }

    @Test
    fun aTallerBarPushesTheContentDownAndKeepsTheCompactTextsRoom() {
        val heights = heroHeights(screenHeight = 540.dp, barHeight = 127.dp)
        assertTrue(heights.compact >= 66.dp)
        assertTrue(heights.expanded > heights.compact)
    }
}
