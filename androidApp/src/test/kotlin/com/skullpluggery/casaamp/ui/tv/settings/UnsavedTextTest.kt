package com.skullpluggery.casaamp.ui.tv.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UnsavedTextTest {
    @Test
    fun aChangedTextIsUnsaved() = assertEquals("Attic", unsavedText(" Attic ", value = "Den", sent = null))

    @Test
    fun theValueItselfOrNoTextLosesNothing() {
        assertNull(unsavedText("Den ", value = "Den", sent = null))
        assertNull(unsavedText(" ", value = "Den", sent = null))
    }

    @Test
    fun whatWasSentIsNotUnsavedUntilItIsChangedAgain() {
        assertNull(unsavedText("Attic", value = "Den", sent = "Attic "))
        assertEquals("Attic 2", unsavedText("Attic 2", value = "Den", sent = "Attic"))
    }
}
