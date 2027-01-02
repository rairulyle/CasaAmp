package com.skullpluggery.casaamp

import android.Manifest
import android.annotation.SuppressLint
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.car.spokenAsk
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.playback.ControlsRest
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.VolumeKey
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.playback.skipSeconds
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.di.speakerSettings
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.playbackLog
import com.skullpluggery.casaamp.ui.common.PlaybackViewModel
import com.skullpluggery.casaamp.ui.common.isTelevision
import com.skullpluggery.casaamp.ui.tv.CasaAmpRoot
import com.skullpluggery.casaamp.ui.tv.nav.PageRequests
import com.skullpluggery.casaamp.ui.tv.nav.pageAskedFor
import com.skullpluggery.casaamp.ui.tv.search.SearchRequests
import com.skullpluggery.casaamp.ui.tv.search.searchRequestOf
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
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to { skip(nowPlaying.value.skipSeconds) },
    KeyEvent.KEYCODE_MEDIA_REWIND to { skip(-nowPlaying.value.skipSeconds) },
)

/* Every key the platform would hand to a media session if the app left it unhandled (KeyEvent.isMediaSessionKey
   needs API 31): consumed here, so in the app none reaches this TV's own session. */
internal val mediaSessionKeys = mediaActions.keys + setOf(
    KeyEvent.KEYCODE_HEADSETHOOK,
    KeyEvent.KEYCODE_MEDIA_STOP,
    KeyEvent.KEYCODE_MEDIA_RECORD,
)

internal val volumeKeyOf = mapOf(
    KeyEvent.KEYCODE_VOLUME_UP to VolumeKey.UP,
    KeyEvent.KEYCODE_VOLUME_DOWN to VolumeKey.DOWN,
    KeyEvent.KEYCODE_VOLUME_MUTE to VolumeKey.MUTE,
)

class MainActivity : ComponentActivity() {
    private val session: MaSession by inject()
    private val client: MaClient by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val settings: Settings by inject(speakerSettings)
    private val searches: SearchRequests by inject()
    private val pageRequests: PageRequests by inject()
    private val volumeKeys: VolumeKeys by inject()
    private val controlsRest: ControlsRest by inject()
    private val playback: PlaybackViewModel by viewModel()
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> playbackLog("Permission").i { "notifications: $granted" } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isTelevision(this)) drawBehindSystemBars()
        if (savedInstanceState == null) takeRequest(intent)
        setContent { CasaAmpRoot() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                localSpeaker.isPlaying.first { it }
                askForNotificationsOnce()
            }
        }
    }

    /* The keyboard then takes its room from the screen, which keeps the field in view. A TV's keyboard goes on moving the
       whole window. */
    private fun drawBehindSystemBars() {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        /* Asked again whenever the configuration changes, and then it is to stay as `StatusBarIcons` has set it. */
        val statusBar = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { !bars.isAppearanceLightStatusBars }
        enableEdgeToEdge(statusBarStyle = statusBar, navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeRequest(intent)
    }

    private fun takeRequest(intent: Intent) {
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        searchRequestOf(intent.action, intent.getStringExtra(SearchManager.QUERY), fromHistory)?.let { searches.pending = it }
        pageAskedFor(intent.action, fromHistory)?.let { pageRequests.pending = it }
        if (intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH && !fromHistory) {
            playback.start(spokenAsk(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent::getStringExtra))
        }
    }

    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || settings.getBoolean(NOTIFICATIONS_ASKED_KEY, false)) return
        settings.putBoolean(NOTIFICATIONS_ASKED_KEY, true)
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /* A public method of Activity; only androidx's own override of it is marked as restricted. */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        /* These keys never reach the player's own handling, and are a use of it all the same. */
        if (event.action == KeyEvent.ACTION_DOWN && (event.keyCode in volumeKeyOf || event.keyCode in mediaSessionKeys)) controlsRest.used()
        if (volumeKeyOf[event.keyCode]?.let { takes(it, event) } == true) return true
        if (event.keyCode !in mediaSessionKeys) return super.dispatchKeyEvent(event)
        val action = mediaActions[event.keyCode]
        if (action != null && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) playback.act(action)
        return true
    }

    private fun takes(key: VolumeKey, event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return volumeKeys.up(key)
        val inCall = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
        return volumeKeys.down(key, event.repeatCount, event.eventTime, inCall) { work -> playback.act { work() } }
    }

    override fun onStart() {
        super.onStart()
        localSpeaker.checkConnection()
        client.retryNow()
        if (session.state.value is SessionState.Ready) lifecycleScope.launch { client.verify() }
    }
}
