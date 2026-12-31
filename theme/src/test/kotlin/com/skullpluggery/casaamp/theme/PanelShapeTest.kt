package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class PanelShapeTest {
    private val rounded = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)

    private fun corners(gap: Float, direction: LayoutDirection = LayoutDirection.Ltr): List<Float> =
        when (val outline = PanelShape(rounded) { gap }.createOutline(Size(400f, 800f), direction, Density(2f))) {
            is Outline.Rounded -> outline.roundRect.run { listOf(topLeftCornerRadius, topRightCornerRadius, bottomRightCornerRadius, bottomLeftCornerRadius) }
            else -> RoundRect(0f, 0f, 400f, 800f, CornerRadius.Zero).run { listOf(topLeftCornerRadius, topRightCornerRadius, bottomRightCornerRadius, bottomLeftCornerRadius) }
        }.map { it.x }

    @Test fun besideContentItIsRoundOnThatSideOnly() = assertEquals(listOf(56f, 0f, 0f, 56f), corners(gap = 400f))

    @Test fun atTheWindowsEdgeItIsSquare() = assertEquals(listOf(0f, 0f, 0f, 0f), corners(gap = 0f))

    @Test fun itSquaresOffAsItReachesTheEdge() =
        assertEquals(listOf(56f, 56f, 40f, 20f, 0f), listOf(80f, 56f, 40f, 20f, 0f).map { corners(it).first() })

    @Test fun rightToLeftTheOtherSideIsRound() = assertEquals(listOf(0f, 56f, 56f, 0f), corners(gap = 400f, LayoutDirection.Rtl))

    @Test fun theHairlineGoesWithTheCorners() =
        assertEquals(listOf(1f, 1f, 0.5f, 0f), listOf(400f, 56f, 28f, 0f).map { edgeShown(gap = it, corner = 56f) })

    @Test fun aSquareThemeHasItsHairlineBesideContentAndNoneAtTheEdge() =
        assertEquals(listOf(1f, 0f), listOf(400f, 0f).map { edgeShown(gap = it, corner = 0f) })
}
