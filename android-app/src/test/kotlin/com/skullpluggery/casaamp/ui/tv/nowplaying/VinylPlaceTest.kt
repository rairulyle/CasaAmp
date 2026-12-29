package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VinylPlaceTest {
    private val bars = Edges(top = 24.dp, bottom = 24.dp)
    private val phone = WindowLayout(411.dp, 914.dp, television = false, insets = bars)
    private val unfolded = WindowLayout(701.dp, 841.dp, television = false, insets = bars)

    @Test fun aRecordThatRunsOffTheSideStartsAtTheWindowsEdge() = assertEquals(0.dp, phone.vinylTop)

    @Test fun aWholeRecordStartsUnderTheHandle() = assertTrue(unfolded.vinylTop >= bars.top + handleBottom)

    @Test fun theRecordEndsWhereItsRoomDoes() {
        assertEquals(phone.edges.top + phone.artOverPills!!, phone.vinylTop + phone.vinylHeight)
        assertEquals(unfolded.edges.top + unfolded.artMaxHeight, unfolded.vinylTop + unfolded.vinylHeight)
    }
}
