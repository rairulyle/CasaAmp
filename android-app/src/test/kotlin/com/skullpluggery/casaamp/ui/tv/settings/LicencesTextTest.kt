package com.skullpluggery.casaamp.ui.tv.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class LicencesTextTest {
    @Test
    fun blankLinesSplitTheTextIntoParagraphsThatKeepTheirLines() {
        val text = "CasaAmp\nCopyright\n\n  \nLibraries\n\nktor-io-jvm:3.5.2\n  Apache-2.0\n\n\n"
        assertEquals(listOf("CasaAmp\nCopyright", "Libraries", "ktor-io-jvm:3.5.2\n  Apache-2.0"), paragraphsOf(text))
    }

    /* The page is made from NOTICE at build time, and the GPL asks that whoever gets the app can find its source. */
    @Test
    fun thePageOpensWithWhereToFindTheSource() {
        assertContains(paragraphsOf(File("../NOTICE").readText()).first(), "https://github.com/rairulyle/CasaAmp")
    }
}
