package com.skullpluggery.casaamp.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class InitialTest {
    @Test fun aNameGivesItsFirstLetterInCapitals() = assertEquals("Q", initialOf(" quill"))

    @Test fun anEmojiStaysWhole() = assertEquals("\uD83C\uDFB8", initialOf("\uD83C\uDFB8 quill"))

    @Test fun anEmptyNameHasNone() = assertEquals("", initialOf("  "))
}
