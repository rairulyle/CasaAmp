package com.skullpluggery.casaamp.ui.tv.connect

import com.skullpluggery.casaamp.core.session.SignInError
import kotlin.test.Test
import kotlin.test.assertEquals

class ConnectScreenTest {
    @Test fun onlyFailuresOfTheServerItselfPointAtTheAddress() {
        assertEquals(
            setOf(SignInError.INVALID_ADDRESS, SignInError.UNREACHABLE, SignInError.SERVER_TOO_OLD),
            SignInError.entries.filter { it.isAboutAddress() }.toSet(),
        )
    }
}
