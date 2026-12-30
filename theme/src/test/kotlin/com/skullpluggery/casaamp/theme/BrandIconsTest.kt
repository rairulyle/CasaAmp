package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.addPathNodes
import kotlin.test.Test
import kotlin.test.assertEquals

class BrandIconsTest {
    /* The dot of each of its three branches is one arc: read wrongly, they fall apart. */
    @Test fun theMarkOfHomeAssistantIsReadWhole() {
        val nodes = addPathNodes(BrandIcons.HOME_ASSISTANT_PATH)
        val dots = nodes.filterIsInstance<PathNode.RelativeArcTo>().filter { it.horizontalEllipseRadius == 1.7399f }
        assertEquals(listOf(true to true, true to true, true to true), dots.map { it.isMoreThanHalf to it.isPositiveArc })
        assertEquals(24f, BrandIcons.HomeAssistant.viewportWidth)
    }
}
