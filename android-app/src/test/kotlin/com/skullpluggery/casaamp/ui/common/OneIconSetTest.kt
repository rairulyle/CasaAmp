package com.skullpluggery.casaamp.ui.common

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

private const val MATERIAL_ICONS = "androidx.compose.material" + ".icons"

class OneIconSetTest {
    @Test
    fun everyIconIsOneOfAppIcons() {
        val sources = listOf("../android-app/src", "../theme/src").flatMap { File(it).walk().filter { file -> file.extension == "kt" } }
        assertEquals(emptyList(), sources.filter { MATERIAL_ICONS in it.readText() }.map { it.name })
    }

    @Test
    fun onlyThePlaceholdersPickTheIconOfAMissingPicture() {
        val sources = listOf("../android-app/src/main", "../theme/src/main").flatMap { File(it).walk().filter { file -> file.extension == "kt" } }
        val picking = sources.filter { "AppIcons.Missing" in it.readText() || "R.drawable.ic_missing_" in it.readText() }
        assertEquals(setOf("Placeholders.kt", "PlaceholderDrawable.kt"), picking.map { it.name }.toSet())
    }
}
