package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import com.skullpluggery.casaamp.ui.common.handleBend
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalMaterial3Api::class)
class SheetHandleBendTest {
    @Test fun theHandleIsAPillAtRestAndOnTheWayUpAndAnArrowOnceTheSheetIsPulledDown() =
        assertEquals(listOf(0f, 0f, 0.5f, 1f, 1f), listOf(200f, 500f, 550f, 600f, 900f).map { handleBend(offset = it, rest = 500f, bentBy = 100f) })

    @Test fun aSheetBelongsOnTheWindowsBottomAndOneHalfwayUpAtTheMiddle() {
        assertEquals(300f, sheetRest(SheetValue.Expanded, window = 1000f, height = 700))
        assertEquals(500f, sheetRest(SheetValue.PartiallyExpanded, window = 1000f, height = 700))
        assertEquals(600f, sheetRest(SheetValue.PartiallyExpanded, window = 1000f, height = 400), "what is in it has become less than half")
    }
}
