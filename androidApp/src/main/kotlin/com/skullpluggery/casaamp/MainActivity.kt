package com.skullpluggery.casaamp

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.CasaAmpRoot
import com.skullpluggery.casaamp.ui.tv.nowplaying.SKIP_SECONDS
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

private val mediaActions: Map<Int, suspend SelectedSpeaker.() -> Unit> = mapOf(
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to { playPause() },
    KeyEvent.KEYCODE_MEDIA_PLAY to { if (nowPlaying.value?.isPlaying == false) playPause() },
    KeyEvent.KEYCODE_MEDIA_PAUSE to { if (nowPlaying.value?.isPlaying == true) playPause() },
    KeyEvent.KEYCODE_MEDIA_NEXT to { next() },
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to { previous() },
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to { skip(SKIP_SECONDS) },
    KeyEvent.KEYCODE_MEDIA_REWIND to { skip(-SKIP_SECONDS) },
)

class MainActivity : ComponentActivity() {
    private val session: MaSession by inject()
    private val client: MaClient by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val playback: PlaybackViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CasaAmpTheme {
                CasaAmpRoot()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action = mediaActions[event.keyCode] ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) playback.act(action)
        return true
    }

    override fun onStart() {
        super.onStart()
        localSpeaker.checkConnection()
        if (session.state.value is SessionState.Ready) lifecycleScope.launch { client.verify() }
    }
}
