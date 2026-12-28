package com.skullpluggery.casaamp.ui.tv.connect

import com.skullpluggery.casaamp.R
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

    @Test fun aDeviceWithoutACertificateChooserIsToldToInstallTheCertificate() {
        assertEquals(R.string.error_client_certificate, SignInError.CLIENT_CERTIFICATE.message(canChooseCertificate = true))
        assertEquals(R.string.error_client_certificate_install, SignInError.CLIENT_CERTIFICATE.message(canChooseCertificate = false))
        assertEquals(R.string.error_unreachable, SignInError.UNREACHABLE.message(canChooseCertificate = false))
    }
}
