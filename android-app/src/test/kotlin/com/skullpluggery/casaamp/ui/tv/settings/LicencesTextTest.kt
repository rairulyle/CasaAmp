package com.skullpluggery.casaamp.ui.tv.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class LicencesTextTest {
    @Test
    fun blankLinesSplitTheTextIntoParagraphsThatKeepTheirLines() {
        val text = "CasaAmp\nCopyright\n\n  \nLibraries\n\nktor-io-jvm:3.5.2\n  Apache-2.0\n\n\n"
        assertEquals(listOf("CasaAmp\nCopyright", "Libraries", "ktor-io-jvm:3.5.2\n  Apache-2.0"), paragraphsOf(text))
    }
}
