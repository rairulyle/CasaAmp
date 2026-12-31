package com.skullpluggery.casaamp.ui.tv.connect

import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SignInPath
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EntryPagesTest {
    private val server = EntryPage.SignIn(SignInStep.SERVER)
    private val password = EntryPage.SignIn(SignInStep.PASSWORD)
    private val otherDevice = EntryPage.SignIn(SignInStep.OTHER_DEVICE)
    private val first = SignInPath().at(listOf(SignInStep.PASSWORD))
    private val second = first.to(SignInStep.OTHER_DEVICE)

    @Test fun backGoesOnePageAtATimeToTheAccountsAndThenOutOfTheApp() {
        assertEquals(password, pageBehind(signingIn = true, second, hasAccounts = true))
        assertEquals(server, pageBehind(signingIn = true, first, hasAccounts = true))
        assertEquals(EntryPage.Accounts, pageBehind(signingIn = true, SignInPath(), hasAccounts = true))
        assertNull(pageBehind(signingIn = true, SignInPath(), hasAccounts = false))
        assertNull(pageBehind(signingIn = false, first, hasAccounts = true))
    }

    @Test fun aPageComesFromTheSideItLiesOn() {
        assertEquals(PageWay.Forward, entryWay(EntryPage.Accounts, server, SignInPath()))
        assertEquals(PageWay.Forward, entryWay(server, password, first))
        assertEquals(PageWay.Forward, entryWay(password, otherDevice, second))
        assertEquals(PageWay.Back, entryWay(otherDevice, password, first))
        assertEquals(PageWay.Back, entryWay(password, server, SignInPath()))
        assertEquals(PageWay.Back, entryWay(server, EntryPage.Accounts, SignInPath()))
    }

    @Test fun theAddressFieldShowsOnceItIsNeeded() {
        val found = ServerPickerState.Ui(searched = true, servers = listOf(DiscoveredServer("a", "Attic", "http://192.0.2.20:8095", null)))
        assertFalse(addressFieldShown(asked = false, typed = "", ServerPickerState.Ui()))
        assertFalse(addressFieldShown(asked = false, typed = "", ServerPickerState.Ui(scanning = true)))
        assertFalse(addressFieldShown(asked = false, typed = "http://192.0.2.20:8095", found))
        assertTrue(addressFieldShown(asked = true, typed = "", found))
        assertTrue(addressFieldShown(asked = false, typed = "https://music.example.com", found))
        assertTrue(addressFieldShown(asked = false, typed = "", ServerPickerState.Ui(searched = true)))
        assertTrue(addressFieldShown(asked = false, typed = "", ServerPickerState.Ui(localNetworkWanted = true)))
    }
}
