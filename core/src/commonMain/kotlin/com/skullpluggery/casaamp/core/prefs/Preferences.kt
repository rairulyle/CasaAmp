package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.statistics.StatsPeriod
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.update.VersionChange
import com.skullpluggery.casaamp.core.update.versionChange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val OLD_THEME_KEY = "theme"
private const val NOW_PLAYING_LOOK_KEY = "now_playing_look"
private const val STREAM_FORMAT_KEY = "stream_format"
private const val SPEAKER_DELAY_KEY = "speaker_delay_ms"
private const val LAST_VERSION_KEY = "last_version"

private const val SPEAKER_DELAY_STEP_MS = 10

/* A stream reaches the speaker only 250 ms before it is due. Playing earlier spends that time, which opening the output
   needs too, and what is then late is cut from the start of the music. */
private val speakerDelayRange = 0..200

private val Enum<*>.stored: String get() = name.lowercase()

/* One theme used to be chosen for the whole app. Only Vinyl differed from the rest, and only on now playing. */
private fun Settings.splitOldTheme() {
    val theme = getStringOrNull(OLD_THEME_KEY) ?: return
    if (theme == "vinyl") putString(NOW_PLAYING_LOOK_KEY, NowPlayingLook.VINYL.stored)
    remove(OLD_THEME_KEY)
}

/* Opus used to be stored by what it was for. */
private fun Settings.nameSmallerFormat() {
    if (getStringOrNull(STREAM_FORMAT_KEY) == "smaller") putString(STREAM_FORMAT_KEY, StreamFormat.OPUS.stored)
}

class Preferences(private val settings: Settings) {
    init {
        settings.splitOldTheme()
        settings.nameSmallerFormat()
    }

    private inner class Flag(private val key: String, default: Boolean) {
        private val state = MutableStateFlow(settings.getBoolean(key, default))
        val value: StateFlow<Boolean> = state.asStateFlow()

        fun set(on: Boolean) {
            settings.putBoolean(key, on)
            state.value = on
        }
    }

    /* A stored value this version does not know shows the default, and is kept until something is chosen. */
    private inner class Choice<T : Enum<T>>(private val key: String, entries: List<T>, default: T) {
        private val state = MutableStateFlow(settings.getStringOrNull(key).let { stored -> entries.firstOrNull { it.stored == stored } } ?: default)
        val value: StateFlow<T> = state.asStateFlow()

        fun set(choice: T) {
            settings.putString(key, choice.stored)
            state.value = choice
        }
    }

    private val lyrics = Flag("show_lyrics", default = true)
    private val volumeInPlayer = Flag("volume_in_player", default = true)
    private val otherSpeakerControls = Flag("controls_for_other_speakers", default = true)
    private val effects = Flag("reduce_effects", default = false)
    private val matchOutputFlag = Flag("match_output", default = true)
    private val highRates = Flag("high_sample_rates", default = false)
    private val deepStream = Flag("stream_24_bit", default = true)
    private val openOnPlay = Flag("open_now_playing_on_play", default = true)
    private val nowPlayingWhenIdle = Flag("now_playing_when_idle", default = true)
    private val deviceAsSpeaker = Flag("use_as_speaker", default = true)
    private val signInOnStart = Flag("auto_sign_in", default = true)
    private val carLyrics = Flag("lyrics_in_car", default = false)
    private val releaseChecks = Flag("check_for_releases", default = true)

    private val speakerDelay = MutableStateFlow(settings.getInt(SPEAKER_DELAY_KEY, 0).coerceIn(speakerDelayRange))

    private val colors = Choice("color_source", ColorSource.entries, ColorSource.DYNAMIC)
    private val home = Choice("home_look", HomeLook.entries, HomeLook.STANDARD)
    private val nowPlaying = Choice(NOW_PLAYING_LOOK_KEY, NowPlayingLook.entries, NowPlayingLook.COVER)
    private val lyricsStyle = Choice("lyrics_look", LyricsLook.entries, LyricsLook.CLASSIC)
    private val library = Choice("library_look", LibraryLook.entries, LibraryLook.STANDARD)
    private val controls = Choice("player_controls_stay", ControlsStay.entries, ControlsStay.SECONDS_3)
    private val format = Choice(STREAM_FORMAT_KEY, StreamFormat.entries, StreamFormat.LOSSLESS)

    val colorSource: StateFlow<ColorSource> = colors.value
    val homeLook: StateFlow<HomeLook> = home.value
    val nowPlayingLook: StateFlow<NowPlayingLook> = nowPlaying.value
    val lyricsLook: StateFlow<LyricsLook> = lyricsStyle.value
    val libraryLook: StateFlow<LibraryLook> = library.value
    val showLyrics: StateFlow<Boolean> = lyrics.value
    val showVolumeInPlayer: StateFlow<Boolean> = volumeInPlayer.value

    /* Whether the system's media controls also show what plays on another speaker. */
    val controlsForOtherSpeakers: StateFlow<Boolean> = otherSpeakerControls.value
    val reduceEffects: StateFlow<Boolean> = effects.value
    val matchOutput: StateFlow<Boolean> = matchOutputFlag.value
    val streamFormat: StateFlow<StreamFormat> = format.value

    /*
     * Whether a USB DAC is sent more than 48 kHz. Off, because some devices take such a rate for a DAC and then play it
     * with a constant crackle, which nothing tells the app.
     */
    val highSampleRates: StateFlow<Boolean> = highRates.value

    /* Of a lossless codec chosen by name; a format that follows the audio output takes its depth from there. */
    val prefer24Bit: StateFlow<Boolean> = deepStream.value
    val controlsStay: StateFlow<ControlsStay> = controls.value
    val openNowPlayingOnPlay: StateFlow<Boolean> = openOnPlay.value
    val showNowPlayingWhenIdle: StateFlow<Boolean> = nowPlayingWhenIdle.value
    val useAsSpeaker: StateFlow<Boolean> = deviceAsSpeaker.value
    val autoSignIn: StateFlow<Boolean> = signInOnStart.value
    val checkForReleases: StateFlow<Boolean> = releaseChecks.value

    /* Whether the line that is sung stands in for the artist on the player a car draws. */
    val lyricsInCar: StateFlow<Boolean> = carLyrics.value

    /* How late what this device is plugged into, such as a receiver or a soundbar, plays what it is given. */
    val speakerDelayMs: StateFlow<Int> = speakerDelay.asStateFlow()

    val accounts = AccountPreferences(settings)

    /* `accountId` is an `Account.id`: every account on this device keeps its own choice. */
    fun statsPeriod(accountId: String): StatsPeriod = StatsPeriod.fromKey(accounts.of(accountId).statsPeriod)

    fun setStatsPeriod(accountId: String, period: StatsPeriod) = accounts.update(accountId) { it.copy(statsPeriod = period.key) }

    fun setColorSource(source: ColorSource) = colors.set(source)
    fun setHomeLook(look: HomeLook) = home.set(look)
    fun setNowPlayingLook(look: NowPlayingLook) = nowPlaying.set(look)
    fun setLyricsLook(look: LyricsLook) = lyricsStyle.set(look)
    fun setLibraryLook(look: LibraryLook) = library.set(look)
    fun setShowLyrics(on: Boolean) = lyrics.set(on)
    fun setShowVolumeInPlayer(on: Boolean) = volumeInPlayer.set(on)
    fun setControlsForOtherSpeakers(on: Boolean) = otherSpeakerControls.set(on)
    fun setReduceEffects(on: Boolean) = effects.set(on)
    fun setMatchOutput(on: Boolean) = matchOutputFlag.set(on)
    fun setHighSampleRates(on: Boolean) = highRates.set(on)
    fun setStreamFormat(choice: StreamFormat) = format.set(choice)
    fun setPrefer24Bit(on: Boolean) = deepStream.set(on)
    fun setControlsStay(choice: ControlsStay) = controls.set(choice)
    fun setOpenNowPlayingOnPlay(on: Boolean) = openOnPlay.set(on)
    fun setShowNowPlayingWhenIdle(on: Boolean) = nowPlayingWhenIdle.set(on)
    internal fun setUseAsSpeaker(on: Boolean) = deviceAsSpeaker.set(on)
    fun setAutoSignIn(on: Boolean) = signInOnStart.set(on)
    fun setLyricsInCar(on: Boolean) = carLyrics.set(on)
    fun setCheckForReleases(on: Boolean) = releaseChecks.set(on)

    /* Remembers `installed` too, so an update is told of once. */
    fun takeVersionChange(installed: String): VersionChange =
        versionChange(settings.getStringOrNull(LAST_VERSION_KEY), installed).also { settings.putString(LAST_VERSION_KEY, installed) }

    fun stepSpeakerDelay(up: Boolean) {
        val next = (speakerDelay.value + if (up) SPEAKER_DELAY_STEP_MS else -SPEAKER_DELAY_STEP_MS).coerceIn(speakerDelayRange)
        settings.putInt(SPEAKER_DELAY_KEY, next)
        speakerDelay.value = next
    }
}
