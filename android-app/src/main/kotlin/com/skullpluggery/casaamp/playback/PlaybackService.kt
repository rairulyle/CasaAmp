package com.skullpluggery.casaamp.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.ListenableFuture
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.di.serviceInForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private const val CHANNEL_ID = "playback"
private const val NOTIFICATION_ID = 1
private const val LOCK_TAG = "CasaAmp:Playback"
private const val NOT_IN_FOREGROUND = 0

private val log = playbackLog("Service")

/* Runs while this TV is a wanted speaker. It is started as a plain service while the app is visible;
   media3 promotes it to the foreground when playback starts and keeps it there for the speaker's grace
   after a pause, so a resume within that time needs no new promotion. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val speaker: SelectedSpeaker by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val presence: PresenceDriver by inject()
    private val appScope: CoroutineScope by inject()
    private val inForeground: MutableStateFlow<Boolean> by inject(serviceInForeground)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var stopWatch: Job? = null
    private var lastStartId = 0
    private var wifiLock: WifiManager.WifiLock? = null
    private val wakeLock: PowerManager.WakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, LOCK_TAG).apply { setReferenceCounted(false) }
    }

    override fun onCreate() {
        super.onCreate()
        log.i { "service created" }
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.playback_channel_name))
                .build(),
        )
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.playback_channel_name)
                .setNotificationId(NOTIFICATION_ID)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification) },
        )
        setForegroundServiceTimeoutMs(STOPPED_GRACE_MS)
        setListener(
            object : Listener {
                override fun onForegroundServiceStartNotAllowedException() {
                    log.w { "the system refused to put playback in the foreground" }
                    presence.refusePlayback()
                }
            },
        )
        val built = MediaSession.Builder(this, MaSessionPlayer(speaker, localSpeaker.isPlaying, appScope, mainScope))
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .setBitmapLoader(CacheBitmapLoader(SessionArtwork(this, appScope)))
            .build()
        session = built
        addSession(built)
        mainScope.launch { localSpeaker.isStreaming.collect(::keepAwake) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        log.i { "service start command $startId, wanted=${presence.serviceWanted.value}" }
        if (stopWatch == null) {
            stopWatch = mainScope.launch {
                presence.serviceWanted.collect { wanted -> if (!wanted) stopUnwanted(lastStartId) }
            }
        }
        if (!presence.serviceWanted.value) stopUnwanted(startId)
        return START_NOT_STICKY
    }

    override fun onUpdateNotificationAsync(session: MediaSession, startInForegroundRequired: Boolean): ListenableFuture<Void?> =
        super.onUpdateNotificationAsync(session, startInForegroundRequired).also { update ->
            update.addListener({ setInForeground(isInForeground(startInForegroundRequired)) }, ContextCompat.getMainExecutor(this))
        }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val playing = localSpeaker.isPlaying.value
        log.i { "task removed, playing=$playing" }
        if (!playing) stopSelf()
    }

    override fun onDestroy() {
        log.i { "service destroyed" }
        setInForeground(false)
        keepAwake(false)
        mainScope.cancel()
        session?.run {
            removeSession(this)
            player.release()
            release()
        }
        session = null
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    private fun stopUnwanted(startId: Int) {
        log.i { "stopping the service: not wanted (start $startId)" }
        stopSelfResult(startId)
    }

    private fun setInForeground(foreground: Boolean) {
        if (inForeground.value != foreground) log.i { "service foreground=$foreground" }
        inForeground.value = foreground
    }

    private fun isInForeground(requested: Boolean): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) foregroundServiceType != NOT_IN_FOREGROUND else requested

    /* Android keeps the processor awake for audio that is heard, not while this device is silent in its group. */
    @SuppressLint("WakelockTimeout") // Music can stream for hours: the end of the stream releases the lock, and so does the service.
    private fun keepAwake(hold: Boolean) {
        holdWifi(hold)
        when {
            hold && !wakeLock.isHeld -> wakeLock.acquire()
            !hold && wakeLock.isHeld -> wakeLock.release()
        }
    }

    private fun holdWifi(hold: Boolean) {
        val lock = wifiLock ?: if (hold) createWifiLock() else null
        when {
            lock == null -> Unit
            hold && !lock.isHeld -> lock.acquire()
            !hold && lock.isHeld -> lock.release()
        }
    }

    // Below Android 14 this is the mode that keeps the radio at full power with the screen off; newer releases map it to low latency.
    @Suppress("DEPRECATION")
    private fun createWifiLock(): WifiManager.WifiLock? =
        ContextCompat.getSystemService(applicationContext, WifiManager::class.java)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, LOCK_TAG)
            ?.apply { setReferenceCounted(false) }
            ?.also { wifiLock = it }

    companion object {
        fun start(context: Context) {
            try {
                context.startService(Intent(context, PlaybackService::class.java))
            } catch (e: IllegalStateException) {
                log.w { "the service could not be started: ${e::class.simpleName}" }
            }
        }
    }
}
