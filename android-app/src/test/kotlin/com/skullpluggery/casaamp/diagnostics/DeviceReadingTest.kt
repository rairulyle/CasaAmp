package com.skullpluggery.casaamp.diagnostics

import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.diagnostics.ReportRow
import com.skullpluggery.casaamp.ui.common.Hinge
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.settings.windowFactsOf
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceReadingTest {
    @Test
    fun anInstallerIsToldByItsKindOnly() = assertEquals(
        listOf("Google Play", "a downloaded file", "another app", "not known, as with adb"),
        listOf("com.android.vending", "com.google.android.packageinstaller", "com.example.private.store", null).map(::installerText),
    )

    @Test
    fun aVpnIsToldWithoutItsName() = assertEquals(
        listOf("mobile data, VPN active, metered", "Wi-Fi, no VPN", "of another kind, VPN active, without internet"),
        listOf(
            networkText(listOf("mobile data"), vpn = true, metered = true, online = true),
            networkText(listOf("Wi-Fi"), vpn = false, metered = false, online = true),
            networkText(emptyList(), vpn = true, metered = false, online = false),
        ),
    )

    @Test
    fun theWindowIsToldAsTheAppSeesIt() {
        val told = { layout: WindowLayout, foldable: Boolean -> windowFactsOf(layout, foldable, "en-AU").let { listOf(it.form) + it.rows.filter { row -> row.label == "Fold" }.map(ReportRow::value) } }
        assertEquals(
            listOf(listOf("television"), listOf("touch, narrow window"), listOf("touch, wide window", "closed or flat"), listOf("touch, wide window", "half open as a book")),
            listOf(
                told(WindowLayout(960.dp, 540.dp, television = true), false),
                told(WindowLayout(411.dp, 891.dp, television = false), false),
                told(WindowLayout(841.dp, 701.dp, television = false), true),
                told(WindowLayout(841.dp, 701.dp, television = false, hinge = Hinge(upright = true, 420.dp, 421.dp)), true),
            ),
        )
    }
}
