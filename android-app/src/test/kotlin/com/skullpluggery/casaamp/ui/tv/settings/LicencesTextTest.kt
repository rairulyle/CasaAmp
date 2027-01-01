package com.skullpluggery.casaamp.ui.tv.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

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
            "https://github.com/home-assistant/frontend" to "Apache License 2.0",
            "https://github.com/480-Design/Solar-Icon-Set" to "https://creativecommons.org/licenses/by/4.0/",
            "https://github.com/saoudi-h/solar-icons" to "MIT License",
        ).forEach { (source, license) -> assertContains(entries.single { source in it }, license) }
        assertContains(entries, "Copyright (c) 2024 Hakim Saoudi")
    }

    private val shortHeader = Regex(
        """/\*\n \* Contains [^\n]*\((https://[^)]+)\),\n \* licensed under the ([^\n]+)\. Changed for CasaAmp, 2026\.\n( \* The logo is a trademark [^\n]+\n)? \*/\n""",
    )

    private val adapted = mapOf(
        "android-app/src/main/kotlin/com/skullpluggery/casaamp/car" to listOf("CarApp", "CarArtProvider", "CarListScreen", "CarPlayerScreens", "CarTabsScreen", "CasaCarAppService"),
        "android-app/src/main/kotlin/com/skullpluggery/casaamp/playback" to listOf("MaSessionPlayer", "WireVersions"),
        "android-app/src/main/kotlin/com/skullpluggery/casaamp/ui/tv/frame" to listOf("Hero", "HomeHero", "PlayerSheet"),
        "android-app/src/main/kotlin/com/skullpluggery/casaamp/ui/tv/nowplaying" to listOf("LookPicker", "LookPickerState", "LyricsCard", "LyricsFullScreen", "LyricsStage", "MoreActions", "PlayerButtons", "SheetHandle"),
        "core/src/commonMain/kotlin/com/skullpluggery/casaamp/core/car" to listOf("CarLyrics"),
        "theme/src/main/kotlin/com/skullpluggery/casaamp/theme" to listOf("ArmDrag", "BrandIcons", "HomeHeroArt", "Motion", "RecordLettering", "Tonearm", "Turntable", "VinylRecord"),
    ).flatMap { (directory, names) -> names.map { File("../$directory/$it.kt") } }

    @Test
    fun everyAdaptedFileOpensWithAShortHeaderWhoseProjectIsInTheNotice() {
        val entries = paragraphsOf(File("../NOTICE").readText())
        adapted.forEach { file ->
            val (source, license) = assertNotNull(shortHeader.matchAt(file.readText(), 0), "${file.name} has no short header").destructured
            val entry = assertNotNull(entries.singleOrNull { source in it.lines() }, "$source of ${file.name} has no block in NOTICE")
            assertContains(entry.lines(), license)
        }
    }

    @Test
    fun everyFileWithSuchAHeaderIsChecked() {
        val sources = listOf("../android-app/src", "../core/src", "../theme/src").flatMap { root -> File(root).walk().filter { it.extension == "kt" } }
        val credited = sources.filter { file -> file.readText().substringBefore("package ").contains("Changed for CasaAmp") }
        assertEquals(adapted.map { it.canonicalPath }.sorted(), credited.map { it.canonicalPath }.sorted())
    }

    @Test
    fun theIconsNameTheirSets() {
        val icons = File("../theme/src/main/kotlin/com/skullpluggery/casaamp/theme/AppIcons.kt")
        val drawables = File("src/main/res/drawable").listFiles().orEmpty().filter { it.name.startsWith("ic_widget_") || it.name.startsWith("ic_missing_") }
        assertTrue(drawables.isNotEmpty())
        (drawables + icons).map { it.readText() }.forEach { text ->
            listOf("Solar Icon Set by 480 Design and R4IN80W (CC BY 4.0)", "Hakim Saoudi (MIT)", "Changed for CasaAmp, 2026.").forEach { assertContains(text, it) }
        }
    }
}
