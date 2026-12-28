package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import kotlin.test.Test
import kotlin.test.assertEquals

class AddressReasonTest {
    @Test
    fun anUnencryptedAddressSaysWhyItWasRefused() =
        assertEquals(R.string.settings_address_not_encrypted, reasonFor(ChangeAddressError.NOT_ENCRYPTED))

    @Test
    fun everyRefusalButSignedOutHasItsOwnReason() {
        val reasons = ChangeAddressError.entries.associateWith(::reasonFor)
        assertEquals(setOf(ChangeAddressError.NOT_SIGNED_IN), reasons.filterValues { it == null }.keys)
        assertEquals(reasons.size, reasons.values.toSet().size)
    }
}
