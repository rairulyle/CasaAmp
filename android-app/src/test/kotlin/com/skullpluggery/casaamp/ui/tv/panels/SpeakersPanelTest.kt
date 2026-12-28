package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeakersPanelTest {
    private val phone = WindowLayout(369.dp, 905.dp, television = false)
    private val tablet = WindowLayout(1280.dp, 800.dp, television = false)

    @Test fun onlyACompactRowGivesTheLevelsRoomToTheButton() {
        assertFalse(showsLevelInRow(phone, button = true))
        assertTrue(showsLevelInRow(phone, button = false))
        assertTrue(showsLevelInRow(tablet, button = true))
    }
}
