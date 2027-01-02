package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.core.update.AppReleases
import com.skullpluggery.casaamp.core.update.ReleaseSite
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

// adb shell am broadcast -n com.skullpluggery.casaamp.dev/com.skullpluggery.casaamp.debug.DebugPreferencesReceiver --es now_playing_look vinyl (docs/dev-server.md)
class DebugPreferencesReceiver : BroadcastReceiver(), KoinComponent {
    private val preferences: Preferences by inject()
    private val speaker: SelectedSpeaker by inject()
    private val releases: AppReleases by inject()
    private val car: CarConnected by inject()
    private val devServers: DevServersSwitch by inject()

    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("releases")?.let { url -> releases.site = ReleaseSite.github.copy(api = url).takeIf { url.isNotEmpty() } }
        intent.getStringExtra("color_source")?.let { name -> preferences.setColorSource(ColorSource.valueOf(name.uppercase())) }
        intent.getStringExtra("now_playing_look")?.let { name -> preferences.setNowPlayingLook(NowPlayingLook.valueOf(name.uppercase())) }
        intent.getStringExtra("lyrics_look")?.let { name -> preferences.setLyricsLook(LyricsLook.valueOf(name.uppercase())) }
        intent.getStringExtra("player_controls_stay")?.let { name -> preferences.setControlsStay(ControlsStay.valueOf(name.uppercase())) }
        intent.getStringExtra("stream_format")?.let { name -> preferences.setStreamFormat(StreamFormat.valueOf(name.uppercase())) }
        if (intent.hasExtra("stream_24_bit")) preferences.setPrefer24Bit(intent.getBooleanExtra("stream_24_bit", true))
        if (intent.hasExtra("reduce_effects")) preferences.setReduceEffects(intent.getBooleanExtra("reduce_effects", false))
        if (intent.hasExtra("show_lyrics")) preferences.setShowLyrics(intent.getBooleanExtra("show_lyrics", true))
        if (intent.hasExtra("volume_in_player")) preferences.setShowVolumeInPlayer(intent.getBooleanExtra("volume_in_player", true))
        if (intent.hasExtra("match_output")) preferences.setMatchOutput(intent.getBooleanExtra("match_output", true))
        if (intent.hasExtra("high_sample_rates")) preferences.setHighSampleRates(intent.getBooleanExtra("high_sample_rates", false))
        if (intent.hasExtra("open_now_playing_on_play")) preferences.setOpenNowPlayingOnPlay(intent.getBooleanExtra("open_now_playing_on_play", true))
        if (intent.hasExtra("now_playing_when_idle")) preferences.setShowNowPlayingWhenIdle(intent.getBooleanExtra("now_playing_when_idle", true))
        if (intent.hasExtra("in_car")) car.pretend(intent.getBooleanExtra("in_car", false))
        /* An extra of another type than --ez keeps the network out. */
        if (intent.hasExtra("dev_servers")) devServers.chosen = intent.getBooleanExtra("dev_servers", true)
        /* The dev server has no Sendspin, so this device is never one of its speakers: naming one of its speakers
           as this device shows this device's audio path stages with the emulator's own output. */
        if (intent.hasExtra("own_player")) speaker.setOwnPlayerId(intent.getStringExtra("own_player")?.takeIf { it.isNotEmpty() })
    }
}
