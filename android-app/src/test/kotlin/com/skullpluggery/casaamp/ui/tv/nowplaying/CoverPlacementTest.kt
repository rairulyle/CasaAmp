package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.COVER_AS_GOOD_AS_GONE
import com.skullpluggery.casaamp.theme.CoverPlace
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.TelevisionInsets
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoverPlacementTest {
    private val phone = touched(411.dp, 914.dp)
    private val phoneSideways = touched(914.dp, 411.dp)
    private val unfolded = touched(707.dp, 841.dp)
    private val unfoldedSideways = touched(841.dp, 701.dp)
    private val tablet = touched(1280.dp, 800.dp)
    private val tabletUpright = touched(800.dp, 1280.dp)

    private fun touched(width: Dp, height: Dp) = WindowLayout(width, height, television = false, insets = Edges(top = 24.dp, bottom = 24.dp))

    @Test fun inAnUprightWindowTheCoverSpansTheWholeWidthDownToTheText() {
        listOf(phone, tabletUpright).forEach { layout ->
            val place = assertNotNull(coverPlace(layout))
            assertEquals(1f, place.width)
            assertTrue(place.height in 0.5f..0.63f, "$place in $layout")
            assertTrue(layout.height * place.height <= layout.artMaxHeight + layout.edges.top + 0.5.dp, "over the text in $layout")
        }
    }

    @Test fun inAWideWindowTheCoverSpansTheWholeHeightUpToTheText() {
        listOf(phoneSideways, unfoldedSideways, tablet).forEach { layout ->
            val place = assertNotNull(coverPlace(layout))
            assertEquals(1f, place.height)
            assertEquals(0.44f, place.width, 1e-3f)
        }
    }

    @Test fun onAnOpenFoldHeldUprightTheCoverSpansTheFirstHalf() = assertEquals(CoverPlace(width = 0.5f, height = 1f), coverPlace(touched(752.dp, 835.dp)))

    @Test fun theLyricsCardDoesNotChangeTheCoversSize() {
        listOf(phone, phoneSideways, unfolded, unfoldedSideways, tablet, tabletUpright).forEach { assertEquals(coverPlace(it), coverPlace(it.withLyricsCard()), "$it") }
    }

    @Test fun aSquareCoverLosesLittleOfItsWidth() {
        listOf(phone, touched(360.dp, 800.dp), touched(412.dp, 1000.dp), tabletUpright).forEach { layout ->
            val place = assertNotNull(coverPlace(layout))
            assertTrue(layout.width / (layout.height * place.height) >= 0.849f, "$place in $layout")
        }
    }

    @Test fun textThatTheCardLiftsStandsWhereTheCoverIsAsGoodAsGone() {
        listOf(phone, tabletUpright).flatMap { window -> listOf(1f, 1.3f, 1.5f).map { window.copy(fontScale = it).withLyricsCard() } }.forEach { layout ->
            val cover = layout.height * assertNotNull(coverPlace(layout)).height
            assertTrue(layout.artMaxHeight + layout.textEdges.top >= cover * (1 - COVER_AS_GOOD_AS_GONE) - 0.5.dp, "$layout")
        }
    }

    @Test fun atAFoldTheCoverKeepsToTheFirstHalf() {
        assertEquals(400f / 841, coverPlace(unfoldedSideways.copy(hinge = Hinge(upright = true, start = 400.dp, end = 410.dp)))?.width)
        assertEquals(410f / 841, coverPlace(unfolded.copy(hinge = Hinge(upright = false, start = 410.dp, end = 420.dp)))?.height)
    }

    @Test fun aWindowTooSmallForACoverShowsOnlyItsSurface() = assertNull(coverPlace(touched(369.dp, 500.dp)))

    @Test fun onATelevisionTheCoverStandsBesideTheTextFromEdgeToEdge() =
        assertEquals(CoverPlace(width = 0.44f, height = 1f), coverPlace(WindowLayout(960.dp, 540.dp, television = true, insets = TelevisionInsets)))
}
