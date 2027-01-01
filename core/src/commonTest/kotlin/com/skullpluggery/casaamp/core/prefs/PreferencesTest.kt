package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.update.VersionChange
import kotlin.test.Test
import kotlin.test.assertEquals

class PreferencesTest {
    private val settings = MapSettings()

    private fun Preferences.values() = listOf(showLyrics.value, reduceEffects.value, matchOutput.value)

    @Test fun flagDefaults() = assertEquals(listOf(true, false, true), Preferences(settings).values())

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
        }
        assertEquals(listOf(false, false, true), Preferences(settings).values())
    }

    @Test fun anUpdateIsToldOfOnce() = assertEquals(
        listOf(VersionChange.FIRST_INSTALL, VersionChange.SAME, VersionChange.UPDATED, VersionChange.SAME),
        listOf("0.1.0", "0.1.0", "0.2.0", "0.2.0").map { Preferences(settings).takeVersionChange(it) },
    )

    @Test fun lookingForNewReleasesDefaultsOnAndIsStored() {
        assertEquals(true, Preferences(settings).checkForReleases.value)
        Preferences(settings).setCheckForReleases(false)
        assertEquals(false, Preferences(settings).checkForReleases.value)
    }

    @Test fun matchOutputDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.matchOutput.value)
        preferences.setMatchOutput(false)
        assertEquals(false, preferences.matchOutput.value)
        assertEquals(false, settings.getBooleanOrNull("match_output"))
        assertEquals(false, Preferences(settings).matchOutput.value)
    }

    @Test fun theStreamFormatIsLosslessUntilOneIsChosen() {
        val preferences = Preferences(settings)
        assertEquals(StreamFormat.LOSSLESS, preferences.streamFormat.value)
        assertEquals(emptySet(), settings.keys)
        preferences.setStreamFormat(StreamFormat.PCM)
        assertEquals("pcm", settings.getStringOrNull("stream_format"))
        assertEquals(StreamFormat.PCM, Preferences(settings).streamFormat.value)
    }

    @Test fun aStreamFormatStoredBeforeTheCodecsCouldBeChosenAsksForTheSame() {
        val kept = mapOf("lossless" to StreamFormat.LOSSLESS, "automatic" to StreamFormat.AUTOMATIC, "smaller" to StreamFormat.OPUS)
        assertEquals(
            kept,
            kept.mapValues { (stored, _) ->
                settings.putString("stream_format", stored)
                Preferences(settings).streamFormat.value
            },
        )
        assertEquals("opus", settings.getStringOrNull("stream_format"))
        assertEquals(StreamFormat.OPUS, Preferences(settings).streamFormat.value)
    }

    @Test fun aChosenLosslessCodecIs24BitUntilTurnedOff() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.prefer24Bit.value)
        preferences.setPrefer24Bit(false)
        assertEquals(false, preferences.prefer24Bit.value)
        assertEquals(false, Preferences(settings).prefer24Bit.value)
    }

    @Test fun thePlayersControlsGoAfterThreeSecondsUntilAnotherTimeIsChosen() {
        val preferences = Preferences(settings)
        assertEquals(ControlsStay.SECONDS_3, preferences.controlsStay.value)
        preferences.setControlsStay(ControlsStay.ALWAYS)
        assertEquals("always", settings.getStringOrNull("player_controls_stay"))
        assertEquals(ControlsStay.ALWAYS, Preferences(settings).controlsStay.value)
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

    private fun Preferences.looks() = listOf(colorSource.value, homeLook.value, nowPlayingLook.value, lyricsLook.value, libraryLook.value)

    private val defaults = listOf(ColorSource.DYNAMIC, HomeLook.STANDARD, NowPlayingLook.COVER, LyricsLook.CLASSIC, LibraryLook.STANDARD)
    private val vinylPlayer = listOf(ColorSource.DYNAMIC, HomeLook.STANDARD, NowPlayingLook.VINYL, LyricsLook.CLASSIC, LibraryLook.STANDARD)

    @Test fun everyLookStartsWithItsFirstChoice() {
        assertEquals(defaults, Preferences(settings).looks())
        assertEquals(emptySet(), settings.keys)
    }

    @Test fun coloursAndEachLookAreStoredApart() {
        val preferences = Preferences(settings)
        preferences.setColorSource(ColorSource.DYNAMIC)
        preferences.setHomeLook(HomeLook.STANDARD)
        preferences.setNowPlayingLook(NowPlayingLook.VINYL)
        preferences.setLibraryLook(LibraryLook.STANDARD)
        assertEquals(vinylPlayer, preferences.looks())
        assertEquals(vinylPlayer, Preferences(settings).looks())
        assertEquals(
            mapOf("color_source" to "dynamic", "home_look" to "standard", "now_playing_look" to "vinyl", "library_look" to "standard"),
            settings.keys.associateWith { settings.getStringOrNull(it) },
        )
    }

    @Test fun theLyricsLookIsKept() = LyricsLook.entries.forEach { look ->
        Preferences(settings).setLyricsLook(look)
        assertEquals(look.name.lowercase(), settings.getStringOrNull("lyrics_look"))
        assertEquals(look, Preferences(settings).lyricsLook.value)
    }

    @Test fun oledBlackIsKept() {
        Preferences(settings).setColorSource(ColorSource.OLED_BLACK)
        assertEquals("oled_black", settings.getStringOrNull("color_source"))
        assertEquals(ColorSource.OLED_BLACK, Preferences(settings).colorSource.value)
    }

    @Test fun aLookFromALaterVersionShowsTheDefaultAndIsKept() {
        settings.putString("now_playing_look", "cassette")
        assertEquals(defaults, Preferences(settings).looks())
        assertEquals("cassette", settings.getStringOrNull("now_playing_look"))
    }

    @Test fun theOldVinylThemeBecomesTheVinylPlayer() {
        settings.putString("theme", "vinyl")
        assertEquals(vinylPlayer, Preferences(settings).looks())
        assertEquals(setOf("now_playing_look"), settings.keys)
        assertEquals(vinylPlayer, Preferences(settings).looks())
    }

    @Test fun everyOtherOldThemeBecomesTheDefaults() {
        listOf("dynamic", "glass", "material-you", "").forEach { old ->
            settings.putString("theme", old)
            assertEquals(defaults, Preferences(settings).looks(), old)
            assertEquals(emptySet(), settings.keys, old)
        }
    }

    @Test fun theOldThemeIsSplitOnlyOnce() {
        settings.putString("theme", "vinyl")
        Preferences(settings).setNowPlayingLook(NowPlayingLook.COVER)
        assertEquals(defaults, Preferences(settings).looks())
    }

    @Test fun theVolumeInThePlayerDefaultsOnAndIsStored() {
        val settings = MapSettings()
        val preferences = Preferences(settings)
        assertEquals(true, preferences.showVolumeInPlayer.value)
        preferences.setShowVolumeInPlayer(false)
        assertEquals(false, preferences.showVolumeInPlayer.value)
        assertEquals(false, Preferences(settings).showVolumeInPlayer.value)
    }

    @Test fun theControlsForOtherSpeakersDefaultOnAndAreStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.controlsForOtherSpeakers.value)
        preferences.setControlsForOtherSpeakers(false)
        assertEquals(false, preferences.controlsForOtherSpeakers.value)
        assertEquals(false, Preferences(settings).controlsForOtherSpeakers.value)
    }

    @Test fun openNowPlayingOnPlayDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.openNowPlayingOnPlay.value)
        preferences.setOpenNowPlayingOnPlay(false)
        assertEquals(false, preferences.openNowPlayingOnPlay.value)
        assertEquals(false, settings.getBooleanOrNull("open_now_playing_on_play"))
        assertEquals(false, Preferences(settings).openNowPlayingOnPlay.value)
    }

    @Test fun useAsSpeakerDefaultsOnAndIsStoredForTheDevice() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.useAsSpeaker.value)
        preferences.setUseAsSpeaker(false)
        assertEquals(false, settings.getBooleanOrNull("use_as_speaker"))
        assertEquals(false, Preferences(settings).useAsSpeaker.value)
    }

    @Test fun theSpeakerDelayStartsAtNoneAndIsStoredForTheDevice() {
        val preferences = Preferences(settings)
        assertEquals(0, preferences.speakerDelayMs.value)
        repeat(12) { preferences.stepSpeakerDelay(up = true) }
        preferences.stepSpeakerDelay(up = false)
        assertEquals(110, preferences.speakerDelayMs.value)
        assertEquals(110, settings.getIntOrNull("speaker_delay_ms"))
        assertEquals(110, Preferences(settings).speakerDelayMs.value)
    }

    @Test fun theSpeakerDelayStaysWithinWhatTheStartOfAStreamCanSpare() {
        val preferences = Preferences(settings)
        preferences.stepSpeakerDelay(up = false)
        assertEquals(0, preferences.speakerDelayMs.value)
        repeat(60) { preferences.stepSpeakerDelay(up = true) }
        assertEquals(200, preferences.speakerDelayMs.value)
        settings.putInt("speaker_delay_ms", 9_000)
        assertEquals(200, Preferences(settings).speakerDelayMs.value)
        settings.putInt("speaker_delay_ms", -40)
        assertEquals(0, Preferences(settings).speakerDelayMs.value)
    }

    @Test fun showNowPlayingWhenIdleDefaultsOnAndIsStored() {
        val preferences = Preferences(settings)
        assertEquals(true, preferences.showNowPlayingWhenIdle.value)
        preferences.setShowNowPlayingWhenIdle(false)
        assertEquals(false, preferences.showNowPlayingWhenIdle.value)
        assertEquals(false, settings.getBooleanOrNull("now_playing_when_idle"))
        assertEquals(false, Preferences(settings).showNowPlayingWhenIdle.value)
    }
}
