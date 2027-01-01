package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import kotlin.test.Test
import kotlin.test.assertTrue

class SettingRowSizeTest {
    private val phone = WindowLayout(412.dp, 915.dp, television = false)

    @Test
    fun aRowHoldsItsWordsAndIsHighEnoughForAFinger() {
        listOf(SettingRowSize.InPanel, SettingRowSize.InSettings).forEach {
            assertTrue(it.height >= TouchTarget)
            assertTrue(phone.lineOf(it.label) + phone.lineOf(it.detail) + CasaSpace.small * 2 <= it.height)
        }
    }

    @Test
    fun settingsHaveSmallerWordsThanAPanel() {
        assertTrue(SettingRowSize.InSettings.label.fontSize.value < SettingRowSize.InPanel.label.fontSize.value)
        assertTrue(SettingRowSize.InSettings.detail.fontSize.value < SettingRowSize.InPanel.detail.fontSize.value)
        assertTrue(SettingRowSize.InSettings.value.fontSize.value < SettingRowSize.InPanel.value.fontSize.value)
    }
}
