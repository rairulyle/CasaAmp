package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VolumeButtonSizeTest {
    @Test fun aFingerGetsAWholeTarget() = assertTrue(volumeButtonSize(WindowLayout(369.dp, 905.dp, television = false)) >= TouchTarget)

    @Test fun withARemoteTheyKeepTheirSize() = assertEquals(40.dp, volumeButtonSize(WindowLayout(960.dp, 540.dp, television = true)))
}
