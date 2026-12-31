package com.skullpluggery.casaamp.ui.common.theme

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val sources = listOf("../android-app/src/main", "../theme/src/main").flatMap { File(it).walk().filter { file -> file.extension == "kt" } }

private fun using(pattern: String): Set<String> = Regex(pattern).let { regex -> sources.filter { regex.containsMatchIn(it.readText()) }.map { it.name }.toSet() }

/* A component that brings colors of its own keeps them under every choice of colors, OLED black too. */
class ThemeColorsOnlyTest {
    @Test
    fun theSourcesAreFound() = assertTrue(sources.size > 100)

    @Test
    fun noComponentOfMaterialBringsItsOwnColors() {
        val plain = setOf("Border", "ClickableSurfaceBorder", "ClickableSurfaceColors", "ClickableSurfaceDefaults", "ClickableSurfaceScale", "ClickableSurfaceShape", "ColorScheme", "Icon", "LocalContentColor", "MaterialTheme", "Surface", "SurfaceDefaults", "Text", "darkColorScheme")
        val imported = sources.flatMap { file -> Regex("import androidx\\.tv\\.material3\\.(\\w+)").findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(emptySet(), imported - plain)
        assertEquals(setOf("SheetPanel.kt"), using("androidx\\.compose\\.material"))
    }

    @Test
    fun theSheetIsAllThatIsTakenFromMaterialAndHasTheAppsColors() {
        val sheet = sources.single { it.name == "SheetPanel.kt" }.readText()
        val taken = Regex("import androidx\\.compose\\.material3\\.(\\w+)").findAll(sheet).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("BottomSheetDefaults", "ExperimentalMaterial3Api", "ModalBottomSheet", "SheetState", "SheetValue", "rememberModalBottomSheetState"), taken)
        listOf("shape = CasaTheme", "containerColor = CasaTheme", "contentColor = CasaTheme", "scrimColor = CasaTheme", "val color = CasaTheme").forEach { assertTrue(Regex(it) in sheet, it) }
    }

    @Test
    fun onlyTheThemeReadsMaterialsColors() {
        assertEquals(setOf("Theme.kt"), using("darkColorScheme|MaterialTheme\\.colorScheme"))
        assertEquals(setOf("Focus.kt"), using("ClickableSurfaceDefaults\\.colors\\("))
    }

    @Test
    fun everyRoleOfMaterialIsNamed() {
        val scheme = sources.single { it.name == "Theme.kt" }.readText().substringAfter("= darkColorScheme(").substringBefore("\n)")
        val named = Regex("(\\w+) = colors\\.").findAll(scheme).map { it.groupValues[1] }.toSet()
        val roles = androidx.tv.material3.ColorScheme::class.java.methods.map { it.name }.filter { it.startsWith("get") && it.contains('-') }.map { it.removePrefix("get").substringBefore('-').replaceFirstChar(Char::lowercase) }.toSet()
        assertTrue("primary" in roles)
        assertEquals(roles, named)
    }

    /* A message brings no pill of its own: `MessagePill` shows it, or `MessageSays` where it has a place in a layout. */
    @Test
    fun whatTheAppSaysForAMomentStandsOnOneSurface() {
        assertEquals(setOf("MessageSurface.kt", "MessageArea.kt"), using("messageSurface\\("))
        assertEquals(setOf("CasaColors.kt", "MessageSurface.kt", "TopBar.kt"), using("overArtCurrent"))
        assertEquals(setOf("MessageArea.kt", "AppPanel.kt"), using("\\bMessageSays\\("))
        /* The parts of a bar, a dot and the circle behind an icon. */
        assertEquals(
            setOf("MessageSurface.kt", "SpeakersPanel.kt", "LyricsTiming.kt", "MoreActions.kt"),
            using("background\\([^\\n]*shapes\\.pill"),
        )
    }

    /* Where the system's settings are in front there is nothing of the app to say it in. */
    @Test
    fun theSystemSaysOnlyWhatTheAppCannot() = assertEquals(setOf("LocalNetworkPanel.kt"), using("widget\\.Toast|Snackbar"))

    @Test
    fun aFixedColorIsWrittenOnlyWhereThePaletteCanReplaceIt() =
        assertEquals(setOf("QualityBadge.kt"), using("Color\\(0x|Color\\.(Red|Green|Blue|Yellow|Cyan|Magenta|Gray|DarkGray|LightGray)\\b"))

    @Test
    fun noScreenTakesAColorOrTheLauncherIconFromTheResources() =
        assertEquals(setOf("PlaybackWidgets.kt"), using("R\\.color\\.|ic_launcher|R\\.mipmap\\."))

    @Test
    fun theLogoIsTheMarkAloneInTheThemesColor() {
        assertEquals(1, Regex("<path").findAll(File("../android-app/src/main/res/drawable/brand_mark.xml").readText()).count())
        assertTrue(sources.single { it.name == "EntryFrame.kt" }.readText().contains("R.drawable.brand_mark), contentDescription = null, tint = CasaTheme.colors.text"))
    }
}
