package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsSummaryTest {
    private val server = ServerInfo(serverId = "test", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")
    private val values = SettingsValues(
        session = SessionState.Ready(server, username = "listener", seq = 1, baseUrl = "https://music.example.com"),
        displayName = "Quiet Listener",
        accounts = AccountsViewModel.Ui(),
        signingOut = false,
        addressCheck = AddressCheck.Idle,
        servers = ServerPickerState.Ui(),
        speakerName = "Den",
        speakerCannotConnect = false,
        colorSource = ColorSource.DYNAMIC,
        homeLook = HomeLook.STANDARD,
        nowPlayingLook = NowPlayingLook.COVER,
        lyricsLook = LyricsLook.CLASSIC,
        libraryLook = LibraryLook.STANDARD,
        openNowPlayingOnPlay = true,
        showNowPlayingWhenIdle = false,
        showVolumeInPlayer = true,
        controlsStay = ControlsStay.SECONDS_3,
        showLyrics = true,
        reduceEffects = false,
        useAsSpeaker = true,
        matchOutput = true,
        streamFormat = StreamFormat.AUTOMATIC,
        prefer24Bit = true,
        canPlay24Bit = true,
        speakerDelayMs = 0,
        autoSignIn = true,
        appVersion = "0.1.0",
    )

    private fun SettingsCategory.says(values: SettingsValues) = summary(values, EnglishStrings)

    @Test
    fun playbackSaysWhetherNowPlayingOpensAndLyricsShow() {
        assertEquals("Opens now playing · Lyrics on", SettingsCategory.Playback.says(values))
        assertEquals(
            "Opens now playing · Lyrics off",
            SettingsCategory.Playback.says(values.copy(openNowPlayingOnPlay = false, showNowPlayingWhenIdle = true, showLyrics = false)),
        )
        assertEquals("Lyrics on", SettingsCategory.Playback.says(values.copy(openNowPlayingOnPlay = false)))
    }

    @Test
    fun appearanceNamesTheColoursTheVinylPlayerAndReducedEffects() {
        assertEquals("Dynamic", SettingsCategory.Appearance.says(values))
        assertEquals("Dynamic · Vinyl player", SettingsCategory.Appearance.says(values.copy(nowPlayingLook = NowPlayingLook.VINYL)))
        assertEquals("Dynamic · Effects reduced", SettingsCategory.Appearance.says(values.copy(reduceEffects = true)))
    }

    @Test
    fun thisDeviceNamesTheSpeaker() {
        assertEquals("Den", SettingsCategory.ThisDevice.says(values))
        assertEquals("Not used as a speaker", SettingsCategory.ThisDevice.says(values.copy(useAsSpeaker = false)))
    }

    @Test
    fun aDeviceThatIsNotASpeakerShowsOnlyTheSwitch() {
        fun shown(values: SettingsValues) = SettingsCategory.ThisDevice.settings.filter { it.isShown(values) }
        assertEquals(listOf(Setting.UseAsSpeaker, Setting.SpeakerName, Setting.SpeakerDelay, Setting.StreamFormat, Setting.MatchOutput), shown(values))
        assertEquals(listOf(Setting.UseAsSpeaker), shown(values.copy(useAsSpeaker = false)))
    }

    @Test
    fun matchingTheOutputIsNotOfferedForAStreamItDoesNotChange() {
        val matched = StreamFormat.entries.filter { Setting.MatchOutput.isShown(values.copy(streamFormat = it)) }
        assertEquals(listOf(StreamFormat.LOSSLESS, StreamFormat.AUTOMATIC), matched)
        val deep = StreamFormat.entries.filter { Setting.Stream24Bit.isShown(values.copy(streamFormat = it)) }
        assertEquals(listOf(StreamFormat.FLAC, StreamFormat.PCM), deep)
        assertEquals(false, Setting.Stream24Bit.isShown(values.copy(streamFormat = StreamFormat.FLAC, useAsSpeaker = false)))
        assertEquals(true, Setting.Stream24Bit.isShown(values.copy(streamFormat = StreamFormat.FLAC, canPlay24Bit = false)), "it says why it is not available")
    }

    @Test
    fun highSampleRatesAreOfferedToASpeakerWhoseSystemCanSetADacsMixerAlsoWithoutADac() {
        val able = values.copy(highSampleRates = false)
        assertEquals(StreamFormat.entries - StreamFormat.OPUS, StreamFormat.entries.filter { Setting.HighSampleRates.isShown(able.copy(streamFormat = it)) })
        assertEquals(false, Setting.HighSampleRates.isShown(able.copy(useAsSpeaker = false)))
        assertEquals(false, Setting.HighSampleRates.isShown(able.copy(highSampleRates = null)))
    }

    @Test
    fun aRowThatGoesGivesFocusToOneThatIsStillShown() {
        val all = values.copy(clientCertificate = "listener", highSampleRates = false)
        val without = listOf(all.copy(useAsSpeaker = false), all.copy(streamFormat = StreamFormat.OPUS), all.copy(clientCertificate = null))
        without.forEach { now ->
            val gone = Setting.entries.filter { it.isShown(all) && !it.isShown(now) }
            assertEquals(emptyList(), gone.filterNot { it.givesFocusTo(now)?.isShown(now) == true })
        }
        assertEquals(Setting.StreamFormat, Setting.MatchOutput.givesFocusTo(all))
        assertEquals(Setting.StreamFormat, Setting.Stream24Bit.givesFocusTo(all))
        assertEquals(Setting.SignOut, Setting.RemoveAccount.givesFocusTo(all))
    }

    @Test
    fun theCertificateRowShowsOnlyWhereThereIsOneOrTheServerWantsOne() {
        assertEquals(false, Setting.ClientCertificate.isShown(values))
        assertEquals(true, Setting.ClientCertificate.isShown(values.copy(clientCertificate = "listener")))
        assertEquals(true, Setting.ClientCertificate.isShown(values.copy(certificateWanted = true)))
    }

    @Test
    fun accountNamesThePersonAndTheServer() {
        assertEquals("Quiet Listener · Living Room Server", SettingsCategory.Account.says(values))
        assertEquals("listener · Living Room Server", SettingsCategory.Account.says(values.copy(displayName = null)))
        val connecting = SessionState.Connecting("https://music.example.com", "listener", null)
        assertEquals("Quiet Listener", SettingsCategory.Account.says(values.copy(session = connecting)))
    }

    @Test
    fun aboutSaysTheVersion() {
        assertEquals("Version 0.1.0", SettingsCategory.About.says(values))
    }

    @Test
    fun theSpeakerNameSaysWhatKeepsItFromTakingEffect() {
        assertEquals(null, speakerNameNote(values))
        assertEquals(R.string.audio_fix_not_allowed to false, speakerNameNote(values.copy(speakerNameFixed = true)))
        assertEquals(R.string.playback_failed to true, speakerNameNote(values.copy(speakerNameFixed = true, renameFailure = R.string.playback_failed)))
    }

    @Test
    fun theRowsForNewReleasesShowOnlyInABuildThatOffersThem() {
        val rows = listOf(Setting.CheckForReleases, Setting.CheckNow)
        assertEquals(emptyList(), rows.filter { it.isShown(values) })
        assertEquals(rows, rows.filter { it.isShown(values.copy(releases = ReleaseChecks(daily = false))) })
    }
}
