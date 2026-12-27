package com.skullpluggery.casaamp.ui.tv.settings

import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsLayoutTest {
    @Test
    fun theCategoriesHoldTheirSettingsInOrder() {
        assertEquals(
            listOf(
                SettingsCategory.Playback to listOf(Setting.OpenNowPlayingOnPlay, Setting.NowPlayingWhenIdle, Setting.ShowLyrics),
                SettingsCategory.Appearance to listOf(Setting.Theme, Setting.ReduceEffects),
                SettingsCategory.ThisDevice to listOf(Setting.SpeakerName, Setting.MatchOutput),
                SettingsCategory.Account to listOf(
                    Setting.SignedInAs,
                    Setting.SwitchAccount,
                    Setting.AutoSignIn,
                    Setting.Server,
                    Setting.ServerAddress,
                    Setting.SignOut,
                ),
                SettingsCategory.About to listOf(Setting.Version, Setting.Licences),
            ),
            SettingsCategory.entries.map { it to it.settings },
        )
    }

    @Test
    fun everySettingIsInExactlyOneCategory() {
        assertEquals(Setting.entries.sorted(), SettingsCategory.entries.flatMap { it.settings }.sorted())
    }

    @Test
    fun onlySignOutIsSetApart() {
        assertEquals(listOf(Setting.SignOut), SettingsCategory.entries.mapNotNull { it.apart })
    }
}
