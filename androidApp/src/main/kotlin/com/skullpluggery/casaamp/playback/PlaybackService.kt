package com.skullpluggery.casaamp.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import co.touchlab.kermit.Logger
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

private const val CHANNEL_ID = "playback"
private const val NOTIFICATION_ID = 1
private const val WIFI_LOCK_TAG = "CasaAmp:Playback"

private val log = Logger.withTag("PlaybackService")

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val speaker: SelectedSpeaker by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val presence: PresenceDriver by inject()
    private val appScope: CoroutineScope by inject()
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null
    private var stopWatch: Job? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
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
        setForegroundServiceTimeoutMs(0)
        setListener(
            object : Listener {
                override fun onForegroundServiceStartNotAllowedException() {
                    log.w { "The system refused to keep playback in the foreground" }
                }
            },
        )
        val built = MediaSession.Builder(this, MaSessionPlayer(speaker, appScope, mainScope))
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .build()
        session = built
        addSession(built)
        mainScope.launch { localSpeaker.isPlaying.collect(::holdWifi) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /* startForegroundService obliges the service to enter the foreground in time even when the player
       has not reported playing yet; media3 replaces this notification with its own under the same id. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!isPlaybackOngoing()) enterForeground()
        if (stopWatch == null) {
            stopWatch = mainScope.launch {
                presence.presence.first { !it.serviceRunning }
                ServiceCompat.stopForeground(this@PlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!isPlaybackOngoing()) stopSelf()
    }

    override fun onDestroy() {
        holdWifi(false)
        mainScope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun enterForeground() {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setSilent(true)
            .build()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } catch (e: IllegalStateException) {
            log.w(e) { "Playback could not enter the foreground" }
            stopSelf()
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
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, WIFI_LOCK_TAG)
            ?.apply { setReferenceCounted(false) }
            ?.also { wifiLock = it }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java))
            } catch (e: IllegalStateException) {
                log.w(e) { "Playback could not be started in the foreground" }
            }
        }
    }
}
