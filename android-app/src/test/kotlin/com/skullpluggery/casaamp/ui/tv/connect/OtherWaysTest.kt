package com.skullpluggery.casaamp.ui.tv.connect

import com.skullpluggery.casaamp.core.session.ApprovalSignIn
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.BrowserSignIn
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.SignInStop
import com.skullpluggery.casaamp.ui.common.ConnectViewModel.WaysUi
import kotlin.test.Test
import kotlin.test.assertEquals

class OtherWaysTest {
    private val homeAssistant = BrowserMethod("homeassistant", "Home Assistant")

    @Test fun theBlockIsThereOnlyWithSomethingInIt() {
        assertEquals(true, WaysUi().isEmpty)
        listOf(
            WaysUi(SignInOffer(inBrowser = listOf(homeAssistant))),
            WaysUi(SignInOffer(approval = true)),
            WaysUi(noWay = true),
            WaysUi(browser = BrowserSignIn.State.Stopped(SignInStop.FAILED)),
            WaysUi(approval = ApprovalSignIn.State.Starting),
        ).forEach { assertEquals(false, it.isEmpty, "$it") }
    }

    @Test fun aSignInUnderWayTakesThePlaceOfTheChoice() {
        assertEquals(WaysShown.CHOICE, WaysUi(SignInOffer(approval = true)).shown)
        assertEquals(WaysShown.BROWSER, WaysUi(browser = BrowserSignIn.State.Starting(homeAssistant)).shown)
        assertEquals(WaysShown.APPROVAL, WaysUi(approval = ApprovalSignIn.State.Waiting("ABCD2345", null, 5)).shown)
        assertEquals(WaysShown.CHOICE, WaysUi(approval = ApprovalSignIn.State.Stopped(SignInStop.EXPIRED)).shown)
    }

    @Test fun codesAndTimesAreEasyToRead() {
        assertEquals("ABCD-2345", readableCode("ABCD2345"))
        assertEquals("ABC", readableCode("ABC"))
        assertEquals(listOf("10:00", "9:05", "0:00"), listOf(600, 545, 0).map(::clockOf))
    }
}
