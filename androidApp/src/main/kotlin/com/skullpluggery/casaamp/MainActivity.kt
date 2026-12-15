package com.skullpluggery.casaamp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.di.speakerSettings
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.effects.LocalEffects
import com.skullpluggery.casaamp.ui.common.effects.effectsFor
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.CasaAmpRoot
import com.skullpluggery.casaamp.ui.tv.nowplaying.SKIP_SECONDS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

private const val NOTIFICATIONS_ASKED_KEY = "notifications_asked"

private val mediaActions: Map<Int, suspend SelectedSpeaker.() -> Unit> = mapOf(
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to { playPause() },
    KeyEvent.KEYCODE_MEDIA_PLAY to { if (nowPlaying.value?.isPlaying == false) playPause() },
    KeyEvent.KEYCODE_MEDIA_PAUSE to { if (nowPlaying.value?.isPlaying == true) playPause() },
    KeyEvent.KEYCODE_MEDIA_NEXT to { next() },
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to { previous() },
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to { skip(SKIP_SECONDS) },
    KeyEvent.KEYCODE_MEDIA_REWIND to { skip(-SKIP_SECONDS) },
)

/* Every key the platform would hand to a media session if the app left it unhandled (KeyEvent.isMediaSessionKey
   needs API 31): consumed here, so in the app none reaches this TV's own session. */
private val mediaSessionKeys = mediaActions.keys + setOf(
    KeyEvent.KEYCODE_HEADSETHOOK,
    KeyEvent.KEYCODE_MEDIA_STOP,
    KeyEvent.KEYCODE_MEDIA_RECORD,
)

class MainActivity : ComponentActivity() {
    private val session: MaSession by inject()
    private val client: MaClient by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val settings: Settings by inject(speakerSettings)
    private val preferences: Preferences by inject()
    private val playback: PlaybackViewModel by viewModel()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val reduceEffects by preferences.reduceEffects.collectAsStateWithLifecycle()
            val effects = remember(reduceEffects) { effectsFor(Build.VERSION.SDK_INT, reduceEffects) }
            CompositionLocalProvider(LocalEffects provides effects) {
                CasaAmpTheme {
                    CasaAmpRoot()
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                localSpeaker.isPlaying.first { it }
                askForNotificationsOnce()
            }
        }
    }

    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || settings.getBoolean(NOTIFICATIONS_ASKED_KEY, false)) return
        settings.putBoolean(NOTIFICATIONS_ASKED_KEY, true)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode !in mediaSessionKeys) return super.dispatchKeyEvent(event)
        val action = mediaActions[event.keyCode]
        if (action != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) playback.act(action)
        return true
    }

    override fun onStart() {
        super.onStart()
        localSpeaker.checkConnection()
        if (session.state.value is SessionState.Ready) lifecycleScope.launch { client.verify() }
    }
}
