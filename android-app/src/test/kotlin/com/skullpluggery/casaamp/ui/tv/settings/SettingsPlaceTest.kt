package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingsPlaceTest {
    private fun recreated(place: SettingsPlace): SettingsPlace {
        val saved = with(SettingsPlace.Saver) { SaverScope { true }.save(place) }
        return SettingsPlace.Saver.restore(saved!!)!!
    }

    private fun assertPlace(category: SettingsCategory, row: Setting, place: SettingsPlace) {
        assertEquals(category, place.category)
        assertEquals(row, place.lastRow(category))
    }

    @Test
    fun itOpensOnTheFirstRowOfTheFirstCategory() = assertPlace(SettingsCategory.Playback, Setting.OpenNowPlayingOnPlay, SettingsPlace())

    @Test
    fun aRecreatedScreenIsWhereItWasLeftNotWhereItWasOpened() {
        val place = SettingsPlace()
        place.openAt(Setting.MatchOutput)
        place.category = SettingsCategory.Account
        place.focused(Setting.AutoSignIn)

        val back = recreated(place)
        assertPlace(SettingsCategory.Account, Setting.AutoSignIn, back)
        assertEquals(Setting.MatchOutput, back.lastRow(SettingsCategory.ThisDevice))
        assertTrue(back.rowsShown && back.leftFromRows)
    }

    @Test
    fun openingTheSameSettingAgainGoesBackToIt() {
        val place = SettingsPlace()
        place.openAt(Setting.MatchOutput)
        place.category = SettingsCategory.Playback
        place.focused(Setting.ShowLyrics)
        place.rowsShown = false

        val back = recreated(place)
        back.openAt(Setting.MatchOutput)
        assertPlace(SettingsCategory.ThisDevice, Setting.MatchOutput, back)
        assertTrue(back.rowsShown)
    }
}
