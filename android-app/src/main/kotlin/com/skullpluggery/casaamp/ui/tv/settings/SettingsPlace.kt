package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

private fun categoryOf(setting: Setting) = SettingsCategory.entries.first { setting in it.settings }

/** Where the user is in Settings. */
@Stable
internal class SettingsPlace {
    var category by mutableStateOf(SettingsCategory.entries.first())
    var leftFromRows by mutableStateOf(false)
    var rowsShown by mutableStateOf(false)
    private val lastRows = mutableStateMapOf<SettingsCategory, Setting>()

    fun lastRow(category: SettingsCategory): Setting = lastRows[category] ?: category.settings.first()

    fun focused(row: Setting) {
        lastRows[categoryOf(row)] = row
    }

    fun openAt(setting: Setting) {
        category = categoryOf(setting)
        leftFromRows = true
        rowsShown = true
        focused(setting)
    }

    companion object {
        private const val FIELDS = 3

        val Saver: Saver<SettingsPlace, Any> = listSaver<SettingsPlace, Any>(
            save = { listOf(it.category, it.leftFromRows, it.rowsShown) + it.lastRows.values },
            restore = { saved ->
                SettingsPlace().apply {
                    category = saved[0] as SettingsCategory
                    leftFromRows = saved[1] as Boolean
                    rowsShown = saved[2] as Boolean
                    saved.drop(FIELDS).forEach { focused(it as Setting) }
                }
            },
        )
    }
}

/* Opened again further down the back stack, the screen comes back as it was left, but still starts at `startAt`. */
@Composable
internal fun rememberSettingsPlace(startAt: Setting?): SettingsPlace {
    val place = rememberSaveable(saver = SettingsPlace.Saver) { SettingsPlace() }
    return remember(place) { place.apply { startAt?.let(::openAt) } }
}
