package com.skullpluggery.casaamp.diagnostics

import android.view.WindowManager.LayoutParams
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.tv.frame.kindOf
import com.skullpluggery.casaamp.ui.tv.frame.windowKind
import com.skullpluggery.casaamp.ui.tv.nav.Destination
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
        assertEquals(
            listOf("television", "touch, narrow window", "touch, wide window"),
            listOf(WindowLayout(960.dp, 540.dp, television = true), WindowLayout(411.dp, 891.dp, television = false), WindowLayout(841.dp, 701.dp, television = false)).map { windowFactsOf(it, "en-AU").form },
        )
    }

    @Test
    fun aPageAndAWindowAreToldByTheirKindAlone() {
        val item = Destination.Item(MediaType.ALBUM, "id-7", "library", "Harbour Song", "library://album/id-7", artProxyId = null)
        assertEquals(
            listOf("a page of kind album", "a row of Home", "a folder", "Library", "none"),
            listOf(item, Destination.Row("id-7", "library", "Harbour Song"), Destination.Folder("music/Harbour Song", "Harbour Song"), Destination.Library, null).map(::kindOf),
        )
        assertEquals(
            listOf("page", "sheet or dialog", "popup", "other"),
            listOf(LayoutParams.TYPE_BASE_APPLICATION, LayoutParams.TYPE_APPLICATION, LayoutParams.TYPE_APPLICATION_PANEL, null).map(::windowKind),
        )
    }
}
