package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.SCRUBBED_MILLIS
import com.skullpluggery.casaamp.ui.common.Scrubbed
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.rememberScrubbed
import kotlin.math.roundToInt

/* What the volume keys' pill and the line of now playing's speaker have in common. */
internal enum class VolumePart(val over: Float) { Surface(0f), Name(1f), Glyph(1f), Level(1f) }

/* The one volume between the pill over a page and the line in now playing. It goes with the sheet, as the cover does, and like
   that it is drawn beside the player and not in it: the places in the line are empty meanwhile. */
@Stable
internal class VolumeTravel(private val shared: SharedTransitionScope, private val sheet: PlayerSheet, private val change: Scrubbed, private val motion: Boolean) {
    var window by mutableStateOf(Size.Zero)

    /* Where now playing is laid out, and where each part has its place in that, whatever is seen of it on the way. */
    var player: LayoutCoordinates? = null
    val line = mutableStateMapOf<VolumePart, Rect>()
    val moving: Boolean get() = motion && change.moving
    val toLine: Boolean get() = change.toThere

    /* The keys were in use as it set out. */
    var setOut by mutableStateOf(false)
    val carries: Boolean get() = setOut && moving && lineKnown
    val lineKnown: Boolean get() = line.size == VolumePart.entries.size

    /* How much of the pill there is around the volume, and of what it alone says. It is whole until it is in the line: the
       player's words pass under it. */
    val pillLeft: Float get() = if (moving && lineKnown) 1f - ((1f - sheet.offset - IN_LINE_BY) / (1f - IN_LINE_BY)).coerceIn(0f, 1f) else 1f
    val wordsLeft: Float get() = compactLeft(1f - sheet.offset)

    /* Without a line to go to it leaves with the compact player's words. */
    val left: Float get() = if (setOut && moving && !lineKnown) wordsLeft else 1f

    /* To the line where the growing container has it by then, and on with that. */
    private val path = BoundsTransform { from, to ->
        val opens = change.toThere
        keyframes {
            durationMillis = SCRUBBED_MILLIS
            onSheet(if (opens) to else from, sheet.from, window, IN_LINE_BY) at (SCRUBBED_MILLIS * if (opens) IN_LINE_BY else 1f - IN_LINE_BY).roundToInt()
        }
    }

    @Composable
    fun Modifier.part(part: VolumePart, line: Boolean): Modifier = if (!motion || !change.involves(there = line)) this else with(shared) {
        sharedElement(rememberSharedContentState(part), change.side(there = line), boundsTransform = path, zIndexInOverlay = part.over)
    }
}

private const val IN_LINE_BY = 0.9f

/* Where what is at `place` in now playing is seen while that is `open` so far, at its own size: on the container that grows out of the compact
   player, or, without one, on the sheet that comes up whole. */
internal fun onSheet(place: Rect, compact: Rect?, window: Size, open: Float): Rect {
    if (compact == null) return place.translate(0f, window.height * (1f - open))
    val container = lerp(compact, window.toRect(), open)
    val grown = container.width / window.width
    return place.translate(container.topLeft + place.center * grown - place.center)
}

internal val LocalVolumeTravel = staticCompositionLocalOf<VolumeTravel?> { null }

@Composable
internal fun Modifier.pillPart(part: VolumePart): Modifier {
    val travel = LocalVolumeTravel.current ?: return this
    return with(travel) { part(part, line = false) }
}

/* On a part in the line: it is not drawn while the one that travels stands for it. */
@Composable
internal fun Modifier.linePart(part: VolumePart): Modifier {
    val travel = LocalVolumeTravel.current ?: return this
    DisposableEffect(travel, part) { onDispose { travel.line -= part } }
    return onPlaced { at -> travel.player?.takeIf { it.isAttached }?.let { travel.line[part] = it.localBoundingBoxOf(at, clipBounds = false) } }
        .graphicsLayer { alpha = if (travel.carries) 0f else 1f }
}

/* Around now playing as it is laid out. */
@Composable
internal fun Modifier.holdsVolumeLine(): Modifier {
    val travel = LocalVolumeTravel.current ?: return this
    return onPlaced { travel.player = it }
}

/* Around now playing and the messages over it. It has a scope of its own: in the one around the pages the pill would lie under
   the container that grows. And a change of its own that follows the same sheet: the line has its places only once the player
   is laid out, and what joins a change late makes it longer for all that is in it. */
@Composable
internal fun VolumeTravels(sheet: PlayerSheet, shown: VolumeTarget?, inLine: Boolean, content: @Composable BoxScope.(VolumePill) -> Unit) {
    val motion = LocalEffects.current.motion
    val change = rememberScrubbed(sheet::setsOut) { 1f - sheet.offset }
    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val travel = remember(this, sheet, change, motion) { VolumeTravel(this, sheet, change, motion) }
        CompositionLocalProvider(LocalVolumeTravel provides travel) {
            val pill = rememberVolumePill(travel, shown, inLine)
            travel.setOut = pill.travels
            Box(modifier = Modifier.fillMaxSize().onSizeChanged { travel.window = it.toSize() }) { content(pill) }
            val target = lastOf(shown)
            /* There before it is seen, so that closing has a place to set out from. */
            if (target != null && travel.lineKnown && (shown != null || pill.travels) && change.involves(there = true)) VolumePart.entries.forEach { part ->
                key(part) { travel.line[part]?.let { place -> Box(modifier = with(travel) { Modifier.at(place).part(part, line = true).graphicsLayer { alpha = if (carries) 1f else 0f } }, propagateMinConstraints = true) { VolumePartOf(target, part) } } }
            }
        }
    }
}
