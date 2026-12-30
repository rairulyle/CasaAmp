package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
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

/* Where there is no other song it only gives a little. */
internal fun pulledTo(pulled: Float, canSkip: Boolean): Float = if (canSkip) pulled.coerceIn(-1f, 1f) else pulled * CasaMotion.SONG_EDGE_GIVE

/* How long the other song may take to be known before the player shows again what it shows. */
private const val SONG_AWAITED_MILLIS = 1500L
private val opensAfter = 32.dp

/* The song on the compact player under a finger: it goes along, leaves to that side when it is let go far or fast enough, and
   the other one comes in from the other side once it is known. */
@Stable
internal class SongPull(private val scope: CoroutineScope) {
    private val place = Animatable(0f)
    private var pulled = 0f
    internal var song by mutableStateOf<Any?>(null)
    internal var width by mutableFloatStateOf(1f)
    internal var canSkip = false
    internal var motion = true
    internal var onNext = {}
    internal var onPrevious = {}

    val shift: Float get() = place.value * width
    val alpha: Float get() = (1f - abs(place.value)).coerceIn(0f, 1f)

    fun start() {
        pulled = place.value
    }

    fun pull(by: Float) {
        pulled += by / width
        val to = pulledTo(pulled, canSkip)
        scope.launch { place.snapTo(to) }
    }

    fun letGo(speed: Float, fling: Float) {
        val step = songStep(pulledTo(pulled, canSkip), speed / width, fling / width, canSkip)
        scope.launch {
            if (step == SongStep.None) return@launch settle(0f, speed)
            val side = if (step == SongStep.Next) -1f else 1f
            val before = song
            if (step == SongStep.Next) onNext() else onPrevious()
            settle(side, speed)
            withTimeoutOrNull(SONG_AWAITED_MILLIS) { snapshotFlow { song }.first { it != before } }
            place.snapTo(if (motion) -side else 0f)
            settle(0f, 0f)
        }
    }

    private suspend fun settle(to: Float, speed: Float) {
        if (motion) place.animateTo(to, CasaMotion.songSettles(), initialVelocity = speed / width) else place.snapTo(to)
    }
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
internal fun Modifier.pulledBy(songs: SongPull, onOpen: () -> Unit): Modifier {
    val density = LocalDensity.current
    val fling = with(density) { CasaMotion.songFling.toPx() }
    val opens = with(density) { opensAfter.toPx() }
    val open by rememberUpdatedState(onOpen)
    var up by remember { mutableFloatStateOf(0f) }
    return this
        .onSizeChanged { songs.width = it.width.toFloat().coerceAtLeast(1f) }
        .draggable(rememberDraggableState(songs::pull), Orientation.Horizontal, onDragStarted = { songs.start() }, onDragStopped = { songs.letGo(it, fling) })
        .draggable(
            state = rememberDraggableState { by ->
                val before = up
                up -= by
                if (before < opens && up >= opens) open()
            },
            orientation = Orientation.Vertical,
            onDragStarted = { up = 0f },
        )
}
