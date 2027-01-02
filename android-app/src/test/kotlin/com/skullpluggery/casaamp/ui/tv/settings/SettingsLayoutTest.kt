package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.ui.common.EnglishStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsLayoutTest {
    private fun heading(id: Int?): String? = id?.let { EnglishStrings.get(it) }

    @Test
    fun theCategoriesAreInOrderUnderTheirHeadings() {
        assertEquals(
            listOf(
                null to listOf("Playback", "Appearance"),
                "Device and account" to listOf("This device", "Account"),
                "CasaAmp" to listOf("About"),
            ),
            SettingsCategory.entries.groupBy { it.section }.map { (section, categories) ->
                heading(section.heading) to categories.map { EnglishStrings.get(it.label) }
            },
        )
    }

    @Test
    fun theCategoriesHoldTheirGroupsInOrder() {
        assertEquals(
            mapOf(
                SettingsCategory.Playback to listOf(
                    "Now playing" to listOf(Setting.OpenNowPlayingOnPlay, Setting.NowPlayingWhenIdle, Setting.HideButtons, Setting.VolumeInPlayer, Setting.ControlsForOtherSpeakers),
                    "Lyrics" to listOf(Setting.ShowLyrics),
                ),
                SettingsCategory.Appearance to listOf(
                    "Look" to listOf(Setting.Colors, Setting.HomeLook, Setting.NowPlayingLook, Setting.LyricsLook, Setting.LibraryLook),
                    "Home" to listOf(Setting.HomeRows),
                    "Motion" to listOf(Setting.ReduceEffects),
                ),
                SettingsCategory.ThisDevice to listOf(
                    "Speaker" to listOf(Setting.UseAsSpeaker, Setting.SpeakerName, Setting.SpeakerDelay),
                    "Audio" to listOf(Setting.StreamFormat, Setting.Stream24Bit, Setting.MatchOutput, Setting.HighSampleRates),
                ),
                SettingsCategory.Account to listOf(
                    "Profile" to listOf(Setting.SignedInAs, Setting.SwitchAccount, Setting.AutoSignIn),
                    "Server" to listOf(Setting.Server, Setting.ServerAddress, Setting.ClientCertificate),
                    null to listOf(Setting.RemoveAccount, Setting.SignOut),
                ),
                SettingsCategory.About to listOf(null to listOf(Setting.Version, Setting.CheckForReleases, Setting.CheckNow, Setting.Licences, Setting.Diagnostics, Setting.ReportProblem, Setting.RecordTouches)),
            ),
            SettingsCategory.entries.associateWith { category -> category.groups.map { heading(it.heading) to it.settings } },
        )
    }

    @Test
    fun everySettingIsInExactlyOneGroup() {
        assertEquals(Setting.entries.sorted(), SettingsCategory.entries.flatMap { it.groups }.flatMap { it.settings }.sorted())
    }
}
