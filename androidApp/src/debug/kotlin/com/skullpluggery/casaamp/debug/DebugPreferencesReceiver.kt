package com.skullpluggery.casaamp.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.skullpluggery.casaamp.core.prefs.Preferences
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

// adb shell am broadcast -n com.skullpluggery.casaamp/.debug.DebugPreferencesReceiver --es theme vinyl (docs/dev-server.md)
class DebugPreferencesReceiver : BroadcastReceiver(), KoinComponent {
    private val preferences: Preferences by inject()

    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("theme")?.let(preferences::setTheme)
        if (intent.hasExtra("reduce_effects")) preferences.setReduceEffects(intent.getBooleanExtra("reduce_effects", false))
        if (intent.hasExtra("show_lyrics")) preferences.setShowLyrics(intent.getBooleanExtra("show_lyrics", true))
        if (intent.hasExtra("match_output")) preferences.setMatchOutput(intent.getBooleanExtra("match_output", true))
        if (intent.hasExtra("open_now_playing_on_play")) preferences.setOpenNowPlayingOnPlay(intent.getBooleanExtra("open_now_playing_on_play", true))
        if (intent.hasExtra("now_playing_when_idle")) preferences.setShowNowPlayingWhenIdle(intent.getBooleanExtra("now_playing_when_idle", true))
    }
}
