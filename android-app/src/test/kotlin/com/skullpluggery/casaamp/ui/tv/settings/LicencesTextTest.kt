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

    @Test
    fun everyOutsideSourceIsNamedWithItsLinkAndLicense() {
        val entries = paragraphsOf(File("../NOTICE").readText())
        mapOf(
            "https://github.com/music-assistant/mobile-app" to "Apache License 2.0",
            "https://github.com/realidkroo/Mochy-Music" to "GNU General Public License, version 3",
            "https://github.com/home-assistant/frontend" to "Apache License 2.0",
            "https://github.com/480-Design/Solar-Icon-Set" to "https://creativecommons.org/licenses/by/4.0/",
            "https://github.com/saoudi-h/solar-icons" to "MIT License",
        ).forEach { (source, license) -> assertContains(entries.single { source in it }, license) }
        assertContains(entries, "Copyright (c) 2024 Hakim Saoudi")
    }
}
