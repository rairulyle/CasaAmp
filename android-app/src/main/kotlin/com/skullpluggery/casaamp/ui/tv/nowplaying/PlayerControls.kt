package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import com.skullpluggery.casaamp.core.playback.ControlsRest
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.playback.RemoteKey
import com.skullpluggery.casaamp.core.playback.actionWhileResting
import com.skullpluggery.casaamp.core.playback.controlsMayRest
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.flow.first

private const val COME_MILLIS = 200
private const val GO_MILLIS = 600

/* What goes away with the focus can hand it on by itself, and what takes its place needs a frame to be there. */
private const val FRAMES_BEFORE_FOCUS = 2
private const val FRAMES_FOR_FOCUS = 60

private const val HELD_SKIP_MILLIS = 300L

private val remoteKeys = mapOf(
    Key.DirectionUp to RemoteKey.UP,
    Key.DirectionDown to RemoteKey.DOWN,
    Key.DirectionLeft to RemoteKey.LEFT,
    Key.DirectionRight to RemoteKey.RIGHT,
    Key.DirectionCenter to RemoteKey.CENTER,
    Key.Enter to RemoteKey.CENTER,
    Key.NumPadEnter to RemoteKey.CENTER,
)

/* Now playing's controls, which rest while no one uses them (`ControlsRest`). The key or the finger that brings them back
   does nothing else to them; what the key does to the music is `actionWhileResting`'s. */
@Stable
internal class PlayerControls(private val rest: ControlsRest, shown: State<Boolean>) {
    val shown by shown
    private var uses by mutableIntStateOf(0)
    val inUse: Boolean get() = uses > 0
    private val held = mutableMapOf<Key, PlayerAction?>()

    /* The finger that brought them back is still down. */
    var bringsBack = false
        private set

    fun keep(): () -> Unit {
        uses++
        return { uses-- }
    }

    fun touched(down: Boolean) {
        if (rest.used()) bringsBack = down else if (!down) bringsBack = false
    }

    /* Whether the key is not for what has the focus, up to its release. Held, it goes on seeking each time `again` says so.
       Back is always for the layers. */
    fun takes(key: Key, down: Boolean, again: Boolean, canSeek: Boolean, act: (PlayerAction) -> Unit): Boolean {
        val remote = remoteKeys[key]
        if (!down) return (key in held).also { held -= key }
        val gone = rest.used()
        if (key in held) {
            held[key]?.takeIf { again && it != PlayerAction.PLAY_PAUSE }?.let(act)
            return true
        }
        if (!gone || remote == null) return false
        held[key] = actionWhileResting(remote, canSeek).also { it?.let(act) }
        return true
    }
}

/* Null in a preview, where nothing rests. */
internal val LocalPlayerControls = staticCompositionLocalOf<PlayerControls?> { null }

/* Around now playing and all that opens over it: notes every use, and lets the controls rest. */
@Composable
fun RestingControls(rest: ControlsRest, playing: Boolean, canSeek: Boolean, panelOpen: Boolean, onKey: (PlayerAction) -> Unit, content: @Composable () -> Unit) {
    val shown = rest.shown.collectAsState()
    val controls = remember { PlayerControls(rest, shown) }
    val plays by rememberUpdatedState(playing)
    val panel by rememberUpdatedState(panelOpen)
    val throttle = rememberKeyThrottle(HELD_SKIP_MILLIS)
    val explored by rememberExploredByTouch()
    LaunchedEffect(rest) { rest.watch(snapshotFlow { controlsMayRest(plays, inUse = panel || controls.inUse, exploredByTouch = explored) }) }
    CompositionLocalProvider(LocalPlayerControls provides controls) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controls) {
                    awaitPointerEventScope {
                        while (true) controls.touched(down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed })
                    }
                }
                .onPreviewKeyEvent { controls.takes(it.key, down = it.type == KeyEventType.KeyDown, again = throttle.accepts(it), canSeek, onKey) },
        ) { content() }
    }
}

@Composable
private fun rememberExploredByTouch(): State<Boolean> {
    val manager = LocalContext.current.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    return produceState(manager.isTouchExplorationEnabled, manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { value = it }
        manager.addTouchExplorationStateChangeListener(listener)
        awaitDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
}

/* The controls stay as long as this is so. */
@Composable
internal fun KeepsControls(inUse: Boolean) {
    val controls = LocalPlayerControls.current ?: return
    DisposableEffect(controls, inUse) {
        val done = if (inUse) controls.keep() else null
        onDispose { done?.invoke() }
    }
}

/* On what goes while the controls rest. It keeps its place and takes no layer of its own: a layer would cut a focused
   button that has grown past it. */
@Composable
internal fun Modifier.restsWhenUnused(): Modifier {
    val controls = LocalPlayerControls.current ?: return this
    val motion = LocalEffects.current.motion
    val shown = animateFloatAsState(
        targetValue = if (controls.shown) 1f else 0f,
        animationSpec = if (motion) tween(if (controls.shown) COME_MILLIS else GO_MILLIS) else snap(),
        label = "controlsRest",
    )
    return this
        .graphicsLayer {
            alpha = shown.value
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        .pointerInput(controls) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (controls.bringsBack && event.type == PointerEventType.Press) event.changes.forEach { it.consume() }
                }
            }
        }
}

/* With keys something always has the focus: where nothing of this part of the player has it (it opened, what had it went,
   or the first key came after a finger), and it is not `elsewhere`, `target` takes it. While the controls rest it waits
   there too, so the key after the one that brings them back finds it. */
@Composable
internal fun KeepsFocus(focused: Boolean, elsewhere: Boolean, target: FocusRequester) {
    val touch = byTouch()
    val window = LocalWindowInfo.current
    val rests = LocalPlayerControls.current?.shown == false
    LaunchedEffect(focused, elsewhere, touch, rests, target) {
        if (elsewhere || touch || focused && !rests) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(FRAMES_BEFORE_FOCUS) { withFrameNanos { } }
        repeat(FRAMES_FOR_FOCUS) {
            if (target.tryRequestFocus()) return@LaunchedEffect
            withFrameNanos { }
        }
    }
}
