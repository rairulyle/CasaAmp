package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.library.AlbumSort
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferencesTest {
    private val settings = MapSettings()

    private fun Preferences.values() = listOf(showLyrics.value, reduceEffects.value, matchOutput.value)

    @Test fun defaults() = assertEquals(listOf(true, false, true), Preferences(settings).values())

    @Test fun setAndReadBack() {
        val preferences = Preferences(settings)
        preferences.setShowLyrics(false)
        preferences.setReduceEffects(true)
        preferences.setMatchOutput(false)
        assertEquals(listOf(false, true, false), preferences.values())
        assertEquals(
            mapOf("show_lyrics" to false, "reduce_effects" to true, "match_output" to false),
            settings.keys.associateWith { settings.getBoolean(it, false) },
        )
    }

    @Test fun survivesANewInstance() {
        Preferences(settings).apply {
            setShowLyrics(false)
            setTheme("vinyl")
        }
        assertEquals(listOf(false, false, true), Preferences(settings).values())
        assertEquals("vinyl", Preferences(settings).theme.value)
    }

    @Test fun matchOutputDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.matchOutput.value)
        preferences.setMatchOutput(false)
        assertEquals(false, preferences.matchOutput.value)
        assertEquals(false, settings.getBooleanOrNull("match_output"))
        assertEquals(false, Preferences(settings).matchOutput.value)
    }

    @Test fun autoSignInDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.autoSignIn.value)
        preferences.setAutoSignIn(false)
        assertEquals(false, preferences.autoSignIn.value)
        assertEquals(false, Preferences(settings).autoSignIn.value)
    }

    @Test fun theStatsPeriodIsKeptPerAccount() {
        Preferences(settings).setStatsPeriod("srv/dev", StatsPeriod.ALL_TIME)
        assertEquals(StatsPeriod.ALL_TIME, Preferences(settings).statsPeriod("srv/dev"))
        assertEquals(StatsPeriod.default, Preferences(settings).statsPeriod("srv/other"))
    }

    @Test fun themeDefaultsToTheDefaultTheme() = assertEquals(Themes.default.id, Preferences(settings).theme.value)

    @Test fun themeIsStored() {
        val preferences = Preferences(settings)
        preferences.setTheme("vinyl")
        assertEquals("vinyl", preferences.theme.value)
        assertEquals("vinyl", settings.getStringOrNull("theme"))
    }

    @Test fun anUnknownStoredThemeStillReadsBackAsStored() {
        settings.putString("theme", "from-a-later-version")
        assertEquals("from-a-later-version", Preferences(settings).theme.value)
    }

    @Test fun openNowPlayingOnPlayDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.openNowPlayingOnPlay.value)
        preferences.setOpenNowPlayingOnPlay(false)
        assertEquals(false, preferences.openNowPlayingOnPlay.value)
        assertEquals(false, settings.getBooleanOrNull("open_now_playing_on_play"))
        assertEquals(false, Preferences(settings).openNowPlayingOnPlay.value)
    }

    @Test fun showNowPlayingWhenIdleDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.showNowPlayingWhenIdle.value)
        preferences.setShowNowPlayingWhenIdle(false)
        assertEquals(false, preferences.showNowPlayingWhenIdle.value)
        assertEquals(false, settings.getBooleanOrNull("now_playing_when_idle"))
        assertEquals(false, Preferences(settings).showNowPlayingWhenIdle.value)
    }

    @Test fun theChoiceIsStoredAndShared() {
        val first = Preferences(settings)
        first.setAlbumSort(AlbumSort.NAME_Z_TO_A)
        assertEquals(AlbumSort.NAME_Z_TO_A, first.albumSort.value)
        assertEquals("name_z_to_a", settings.getStringOrNull("album_sort"))
        assertEquals(AlbumSort.NAME_Z_TO_A, Preferences(settings).albumSort.value)
    }
}
