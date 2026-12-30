package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.held
import com.skullpluggery.casaamp.ui.common.settleAt
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class SongStep { Previous, None, Next }

/* `moved` is how far to the right the song is, as a part of the player's width, `speed` how many widths a second. A finger
   that turns back at the end takes the song back. */
internal fun songStep(moved: Float, speed: Float, fling: Float, canSkip: Boolean): SongStep = when {
    !canSkip -> SongStep.None
    moved < 0f && speed < fling && (moved < -CasaMotion.SONG_COMMIT || speed < -fling) -> SongStep.Next
    moved > 0f && speed > -fling && (moved > CasaMotion.SONG_COMMIT || speed > fling) -> SongStep.Previous
    else -> SongStep.None
}

/* How long the other song may take to be known before the player shows again what it shows. */
private const val SONG_AWAITED_MILLIS = 1500L

/* The song on the compact player under a finger: it goes along, leaves to that side when it is let go far or fast enough, and
   the other one comes in from the other side once it is known. No pager: which song is next is the server's to say, and it says
   it only once it plays, so there is no page to show beside this one. Where there is no other song it only gives a little. */
@Stable
internal class SongPull(private val scope: CoroutineScope) {
    private val place = AnchoredDraggableState(SongStep.None, DraggableAnchors { SongStep.Next at -1f; SongStep.None at 0f; SongStep.Previous at 1f })
    private var leaving: Job? = null
    internal var song by mutableStateOf<Any?>(null)
    internal var width by mutableFloatStateOf(1f)
    internal var canSkip = false
    internal var motion = true
    internal var onNext = {}
    internal var onPrevious = {}

    internal val moved: Float get() = place.requireOffset()
    val shift: Float get() = moved * width
    val alpha: Float get() = (1f - abs(moved)).coerceIn(0f, 1f)

    /* A song that is still awaited is no longer: it would come in from the side while a finger has this one. */
    fun start() {
        leaving?.cancel()
        place.held(scope)
    }

    fun pull(by: Float) {
        place.dispatchRawDelta(by / width * if (canSkip) 1f else CasaMotion.SONG_EDGE_GIVE)
    }

    fun letGo(speed: Float, fling: Float) {
        val step = songStep(moved, speed / width, fling / width, canSkip)
        leaving = scope.launch {
            if (step == SongStep.None) return@launch settle(step, speed)
            val before = song
            if (step == SongStep.Next) onNext() else onPrevious()
            settle(step, speed)
            withTimeoutOrNull(SONG_AWAITED_MILLIS) { snapshotFlow { song }.first { it != before } }
            if (motion) place.snapTo(if (step == SongStep.Next) SongStep.Previous else SongStep.Next)
            settle(SongStep.None, 0f)
        }
    }

    private suspend fun settle(to: SongStep, speed: Float) = place.settleAt(to, CasaMotion.songSettles<Float>().takeIf { motion }, speed / width)
}

@Composable
internal fun rememberSongPull(track: NowPlaying, onNext: () -> Unit, onPrevious: () -> Unit): SongPull {
    val scope = rememberCoroutineScope()
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    val songs = remember {
        SongPull(scope).apply {
            this.onNext = { next() }
            this.onPrevious = { previous() }
        }
    }
    val motion = LocalEffects.current.motion
    SideEffect {
        songs.song = track.title to track.subtitle
        songs.canSkip = track.canSkip
        songs.motion = motion
    }
    return songs
}

@Composable
internal fun Modifier.pulledBy(songs: SongPull): Modifier {
    val fling = with(LocalDensity.current) { CasaMotion.songFling.toPx() }
    return this
        .onSizeChanged { songs.width = it.width.toFloat().coerceAtLeast(1f) }
        .draggable(rememberDraggableState(songs::pull), Orientation.Horizontal, onDragStarted = { songs.start() }, onDragStopped = { songs.letGo(it, fling) })
}
