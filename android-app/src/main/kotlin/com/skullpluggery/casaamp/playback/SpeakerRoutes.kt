package com.skullpluggery.casaamp.playback

import android.content.Context
import android.media.MediaRoute2Info
import android.media.MediaRoute2ProviderService
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.media.RoutingSessionInfo
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/* The media session names this as where it plays. */
internal const val SPEAKER_ROUTE = "speaker"

private const val FEATURE = BuildConfig.APPLICATION_ID + ".SPEAKER"

private val log = playbackLog("Route")

private data class Shown(val name: String, val level: Int?)

/* Tells the system which speaker the media controls are for. The remote volume of the session alone is not enough: Android 17
   still names this device as the output unless the app also has a route. Older versions say "Other device" without one.
   Before Android 14 any app that looks for speakers would start this one with it, so there it is switched off. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class SpeakerRouteService : MediaRoute2ProviderService() {
    private val speaker: SelectedSpeaker by inject()
    private val presence: PresenceDriver by inject()
    private val volumeDrag by lazy { VolumeDrag(speaker, speaker.volumeTarget) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            combine(presence.controlsOther, speaker.nowPlaying, speaker.volumeTarget) { other, now, volume -> now?.speakerName?.takeIf { other }?.let { Shown(it, volume?.level) } }
                .distinctUntilChanged()
                .collect(::show)
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun show(shown: Shown?) {
        if (shown == null) {
            if (getSessionInfo(SPEAKER_ROUTE) != null) notifySessionReleased(SPEAKER_ROUTE)
            return notifyRoutes(emptyList())
        }
        notifyRoutes(listOf(routeOf(shown)))
        val session = RoutingSessionInfo.Builder(SPEAKER_ROUTE, packageName).setName(shown.name).addSelectedRoute(SPEAKER_ROUTE)
            .apply {
                if (shown.level != null) setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE).setVolumeMax(LOUDEST).setVolume(shown.level)
            }
            .build()
        if (getSessionInfo(SPEAKER_ROUTE) == null) notifySessionCreated(REQUEST_ID_NONE, session) else notifySessionUpdated(session)
    }

    private fun routeOf(shown: Shown): MediaRoute2Info = MediaRoute2Info.Builder(SPEAKER_ROUTE, shown.name)
        .addFeature(FEATURE)
        .setConnectionState(MediaRoute2Info.CONNECTION_STATE_CONNECTED)
        .setType(MediaRoute2Info.TYPE_REMOTE_SPEAKER)
        .setVisibilityRestricted(setOf(packageName))
        .apply {
            if (shown.level != null) setVolumeHandling(MediaRoute2Info.PLAYBACK_VOLUME_VARIABLE).setVolumeMax(LOUDEST).setVolume(shown.level)
        }
        .build()

    override fun onCreateSession(requestId: Long, packageName: String, routeId: String, sessionHints: Bundle?) = refuse(requestId)

    /* The system's "Stop casting". The speaker stays selected, so the route does too, for as long as the controls do. */
    override fun onReleaseSession(requestId: Long, sessionId: String) {
        log.i { "asked to stop" }
        if (presence.controlsOther.value) act { speaker.pauseSelected() } else show(null)
    }

    override fun onSelectRoute(requestId: Long, sessionId: String, routeId: String) = refuse(requestId)

    override fun onDeselectRoute(requestId: Long, sessionId: String, routeId: String) = refuse(requestId)

    override fun onTransferToRoute(requestId: Long, sessionId: String, routeId: String) = refuse(requestId)

    override fun onSetRouteVolume(requestId: Long, routeId: String, volume: Int) = act { volumeDrag.to(volume) }

    override fun onSetSessionVolume(requestId: Long, sessionId: String, volume: Int) = act { volumeDrag.to(volume) }

    private fun act(work: suspend () -> Unit) {
        scope.launch { attempt { work() } }
    }

    /* The speaker is chosen in the app. */
    private fun refuse(requestId: Long) = notifyRequestFailed(requestId, REASON_REJECTED)
}

/* The system asks the provider for its route only while an app looks for one. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal suspend fun offerSpeakerRoute(context: Context, wanted: StateFlow<Boolean>) {
    val router = MediaRouter2.getInstance(context)
    wanted.collectLatest { on ->
        if (!on) return@collectLatest
        val callback = object : MediaRouter2.RouteCallback() {}
        router.registerRouteCallback(context.mainExecutor, callback, RouteDiscoveryPreference.Builder(listOf(FEATURE), false).build())
        try {
            awaitCancellation()
        } finally {
            router.unregisterRouteCallback(callback)
        }
    }
}
