package com.skullpluggery.casaamp.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.session.MediaSession.Token as MediaSessionToken
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import com.skullpluggery.casaamp.MainActivity
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.car.ANDROID_AUTO
import com.skullpluggery.casaamp.car.CarArtProvider
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.car.CarIds
import com.skullpluggery.casaamp.car.CarSessionCallback
import com.skullpluggery.casaamp.car.CarTree
import com.skullpluggery.casaamp.car.askOf
import com.skullpluggery.casaamp.car.buttonOf
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.car.CarLyrics
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.car.carTabs
import com.skullpluggery.casaamp.core.car.sessionButtonsOf
import com.skullpluggery.casaamp.core.library.LibraryMembers
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.PlayingLikes
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SystemControls
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.di.serviceInForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.util.UUID

private const val CHANNEL_ID = "playback"
private const val NOTIFICATION_ID = 1
private const val LOCK_TAG = "CasaAmp:Playback"
private const val NOT_IN_FOREGROUND = 0

private val log = playbackLog("Service")

private const val OWN_START = "com.skullpluggery.casaamp.OWN_START"
private const val FOREIGN_START_NOTIFICATION_ID = 2

private val buttonActions = setOf(Intent.ACTION_MEDIA_BUTTON, "androidx.media3.session.CUSTOM_NOTIFICATION_ACTION")

/* On every start this app and Media3 make. Nobody else can know it, and it does not outlive the app. */
private val ownStart = UUID.randomUUID().toString()

/* Any app may start this service, now that a car can bind it, and Media3 believes what a start says: it takes two actions for
   the buttons of its own notification, and an unknown `intent.uid` as a reason to stop. So only this app's starts reach it,
   and the buttons, which name the session: `androidx://media3.session/<id>` is what Media3 1.11.1 puts on them. */
internal fun isOwnStart(action: String?, data: String?, mark: String?, sessionId: String): Boolean =
    if (action in buttonActions) data == "androidx://media3.session/$sessionId" else mark == ownStart

internal fun Intent.markedAsOwn(): Intent = putExtra(OWN_START, ownStart)

/* Runs while this device is a wanted speaker, and while its controls are for another one that plays. It is started as a plain service while the app is visible;
   media3 promotes it to the foreground when playback starts and keeps it there for the speaker's grace
   after a pause, so a resume within that time needs no new promotion. */
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class PlaybackService : MediaLibraryService() {
    private val speaker: SelectedSpeaker by inject()
    private val localSpeaker: LocalSpeaker by inject()
    private val presence: PresenceDriver by inject()
    private val appScope: CoroutineScope by inject()
    private val inForeground: MutableStateFlow<Boolean> by inject(serviceInForeground)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val car: CarPlayback by inject()
    private val carLyrics: CarLyrics by inject()
    private val carConnected: CarConnected by inject()
    private val maSession: MaSession by inject()
    private val client: MaClient by inject()
    private val likes: Likes by inject()
    private val members: LibraryMembers by inject()
    private val preferences: Preferences by inject()
    private val carIds: CarIds by inject()
    private val volumeKeys: VolumeKeys by inject()
    private val sessionId = UUID.randomUUID().toString()
    private var session: MediaLibrarySession? = null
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
        val controls = SystemControls(speaker, presence.controlsOther, mainScope)
        val like = PlayingLikes(client, likes, controls.nowPlaying, mainScope)
        val line = combine(carConnected.connected, preferences.lyricsInCar, Boolean::and)
            .flatMapLatest { wanted -> if (wanted) carLyrics.line else flowOf(null) }
            .stateIn(mainScope, SharingStarted.Eagerly, null)
        val remoteVolume = combine(speaker.volumeTarget, playsHere(speaker.ownNowPlaying, localSpeaker.isPlaying), speaker.selectedPlaysHere, carConnected.connected, ::remoteVolumeOf)
            .stateIn(mainScope, SharingStarted.Eagerly, null)
        val player = MaSessionPlayer(
            speaker, controls, localSpeaker.isPlaying, appScope, mainScope, car.asked, car.starting, line, ::startAsked, ::pauseAsked, { CarArtProvider.uriOf(this, it) }, remoteVolume, volumeKeys,
        )
        val callback = CarSessionCallback(this, car, CarTree(this, carIds) { maSession.state.value.baseUrl }, carIds, ::isFromCar, { toggleLike(like) }, mainScope)
        val built = MediaLibrarySession.Builder(this, player, callback)
            .setId(sessionId)
            .setLibraryErrorReplicationMode(MediaLibrarySession.LIBRARY_ERROR_REPLICATION_MODE_FATAL)
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
            )
            .setBitmapLoader(CacheBitmapLoader(SessionArtwork(this, appScope)))
            .build()
        session = built
        addSession(built)
        platformToken.value = built.platformToken
        mainScope.launch { localSpeaker.isStreaming.collect(::keepAwake) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) mainScope.launch { offerSpeakerRoute(applicationContext, presence.controlsOther) }
        mainScope.launch { car.troubles.collect { callback.tell(built, it) } }
        mainScope.launch {
            combine(carConnected.connected, controls.nowPlaying, like.current, likes.known, ::sessionButtonsOf).distinctUntilChanged().collect { buttons ->
                built.setMediaButtonPreferences(buttons.map { buttonOf(this@PlaybackService, it) })
            }
        }
        mainScope.launch {
            merge(maSession.state.newConnections().map {}, accountEnds(maSession.state, maSession.accounts))
                .collect { carTabs.forEach { built.notifyChildrenChanged(carIds.idOf(it), Int.MAX_VALUE, null) } }
        }
        mainScope.launch {
            val outdated = mutableSetOf<String>()
            followLibrary(members.changes, connections = emptyFlow<Unit>(), follow = { change ->
                val touched = callback.outdatedBy(change)
                outdated += touched.keys
                touched.values.maxOrNull() ?: Outdated.NO
            }) {
                outdated.forEach { built.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
                outdated.clear()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    private fun isFromCar(controller: MediaSession.ControllerInfo?) = carConnected.connected.value || controller?.packageName == ANDROID_AUTO

    private val asksFromCar: Boolean get() = isFromCar(session?.controllerForCurrentRequest)

    private fun startAsked(item: MediaItem?) = car.takesPlay(item?.let { askOf(it, carIds) }, asksFromCar)

    private fun pauseAsked() = car.takesPause(asksFromCar)

    private suspend fun toggleLike(like: PlayingLikes) {
        val shown = like.current.value ?: return
        attempt { like.toggle(shown) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isOurs = isOwnStart(intent?.action, intent?.dataString, intent?.getStringExtra(OWN_START), sessionId)
        if (!isOurs) answerForeignStart()
        super.onStartCommand(intent.takeIf { isOurs }, flags, startId)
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
        val playing = localSpeaker.isPlaying.value || presence.otherPlays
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
        platformToken.value = null
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    /* Media3 starts this service itself when playback begins. */
    override fun startForegroundService(service: Intent): ComponentName? = super.startForegroundService(service.markedAsOwn())

    /* Another app may have promised Android that this service comes to the foreground, and Android ends the app that does not:
       so it does, for a moment. Where it already is there, or was only started, there is no such promise. */
    private fun answerForeignStart() {
        log.w { "a start from another app is ignored" }
        if (isInForeground(inForeground.value)) return
        val notification = NotificationCompat.Builder(this, CHANNEL_ID).setSmallIcon(R.drawable.ic_notification).setSilent(true).build()
        try {
            ServiceCompat.startForeground(this, FOREIGN_START_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: IllegalStateException) {
            log.i { "no foreground for it: ${e::class.simpleName}" }
        }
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
        /* For the car's own screens, which show the player of this session. */
        val platformToken = MutableStateFlow<MediaSessionToken?>(null)

        fun start(context: Context) {
            try {
                context.startService(Intent(context, PlaybackService::class.java).markedAsOwn())
            } catch (e: IllegalStateException) {
                log.w { "the service could not be started: ${e::class.simpleName}" }
            }
        }
    }
}
