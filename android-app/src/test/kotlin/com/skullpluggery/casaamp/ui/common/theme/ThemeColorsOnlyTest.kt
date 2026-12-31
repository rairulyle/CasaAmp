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
        assertEquals(emptySet(), using("androidx\\.compose\\.material"))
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
