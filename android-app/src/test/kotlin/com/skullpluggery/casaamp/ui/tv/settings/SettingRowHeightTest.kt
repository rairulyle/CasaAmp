package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertTrue

class SettingRowHeightTest {
    private val phone = WindowLayout(412.dp, 915.dp, television = false)

    @Test
    fun aRowHoldsItsWordsAndIsHighEnoughForAFinger() {
        assertTrue(SettingRowHeight >= TouchTarget)
        assertTrue(phone.lineOf(CasaType.caption) + phone.lineOf(CasaType.small) + CasaSpace.small * 2 <= SettingRowHeight)
    }
}
