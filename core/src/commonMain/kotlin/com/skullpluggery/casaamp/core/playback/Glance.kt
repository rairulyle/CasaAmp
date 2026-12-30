package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/* What shows of the music outside the app's own screens, such as on a home screen. */
sealed interface Glance {
    data object NothingPlaying : Glance

    data class Track(
        val title: String,
        val subtitle: String,
        val speakerName: String,
        val isPlaying: Boolean,
        val canSkip: Boolean,
        val artUrl: String?,
        val showsStarting: Boolean = false,
    ) : Glance
}

enum class GlanceCommand { PREVIOUS, PLAY, PAUSE, NEXT }

/* A speaker is without a title for a moment between two tracks, and unselected while the speakers load. */
private val blankWait = 2.seconds

/* Android gives a press on a home screen ten seconds, the start of the app included. */
private val pressWait = 7.seconds

fun glanceOf(nowPlaying: NowPlaying?): Glance =
    if (nowPlaying == null || !nowPlaying.speakerAvailable || !nowPlaying.hasTrack) {
        Glance.NothingPlaying
    } else {
        Glance.Track(
            title = nowPlaying.title,
            subtitle = nowPlaying.subtitle,
            speakerName = nowPlaying.speakerName,
            isPlaying = nowPlaying.isPlaying,
            canSkip = nowPlaying.canSkip,
            artUrl = nowPlaying.artUrl(ArtSize.S512),
            showsStarting = nowPlaying.showsStarting,
        )
    }

/* Null while it is not known: what showed last then stays, unless a press found no way to the server. */
internal fun glanceOf(state: SessionState, live: Boolean, unreachable: Boolean, nowPlaying: NowPlaying?): Glance? = when {
    live -> glanceOf(nowPlaying)
    state is SessionState.SignedOut || unreachable -> Glance.NothingPlaying
    else -> null
}

/* `verify` tells whether the connection still stands, and ends one that does not. */
@OptIn(ExperimentalCoroutinesApi::class)
class Glances(
    private val session: MaSession,
    private val speaker: SelectedSpeaker,
    private val verify: suspend () -> Boolean,
    scope: CoroutineScope,
) {
    private val unreachable = MutableStateFlow(false)

    /* Null until something is known. */
    val current: StateFlow<Glance?> = combine(session.state, speaker.live, unreachable, speaker.nowPlaying, ::glanceOf)
        .distinctUntilChanged()
        .transformLatest { glance ->
            if (glance == Glance.NothingPlaying && !unreachable.value) delay(blankWait)
            glance?.let { emit(it) }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        speaker.live.filter { it }.onEach { unreachable.value = false }.launchIn(scope)
    }

    /** Waits for the connection and the speaker when the app was not running. Returns in any case, within ten seconds. */
    suspend fun press(command: GlanceCommand) {
        val sent = withTimeoutOrNull(pressWait) {
            awaitConnection()
            combine(speaker.live, speaker.nowPlaying) { live, playing -> live && glanceOf(playing) is Glance.Track }.first { it }
            attempt {
                send(command)
                true
            }
        }
        if (sent == null && !speaker.live.value) unreachable.value = true
    }

    /* The system stops an app in the background without a word, and its connection is then dead on its return. */
    private suspend fun awaitConnection() {
        val before = session.state.value as? SessionState.Ready ?: return
        if (!verify()) session.state.first { it is SessionState.Ready && it.seq != before.seq }
    }

    private suspend fun send(command: GlanceCommand) = when (command) {
        GlanceCommand.PREVIOUS -> speaker.previous()
        GlanceCommand.PLAY -> speaker.playSelected()
        GlanceCommand.PAUSE -> speaker.pauseSelected()
        GlanceCommand.NEXT -> speaker.next()
    }
}
