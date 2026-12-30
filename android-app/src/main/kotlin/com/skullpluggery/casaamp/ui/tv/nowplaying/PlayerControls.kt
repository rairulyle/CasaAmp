package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.skullpluggery.casaamp.core.playback.RestingKey
import com.skullpluggery.casaamp.core.playback.controlsMayRest
import com.skullpluggery.casaamp.core.playback.keyWhile
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.LocalFocusShows
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/* What goes away with the focus can hand it on by itself, and what takes its place needs a frame to be there. */
private const val FRAMES_BEFORE_FOCUS = 2
private const val FRAMES_FOR_FOCUS = 60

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
   does nothing else to them; what the key does to the music is `keyWhile`'s. */
@Stable
internal class PlayerControls(private val rest: ControlsRest, shown: State<Boolean>, private val now: () -> Long = SystemClock::uptimeMillis) {
    private val used by shown

    /* For a finger they come once it lifts: nothing moves away under it. */
    val shown: Boolean get() = used && !bringsBack
    private var gone: State<Float> = mutableFloatStateOf(0f)

    /* How far they are gone, 0 to 1. */
    val rests: Float get() = gone.value
    private var touchedAt: Long? = null
    private var uses by mutableIntStateOf(0)
    val inUse: Boolean get() = uses > 0
    private val held = mutableSetOf<Key>()
    private var release: (() -> Unit)? = null

    /* The finger that brought them back is still down. */
    var bringsBack by mutableStateOf(false)
        private set

    fun keep(): () -> Unit {
        uses++
        return { uses-- }
    }

    /* A finger that stays down, such as one that holds a slider still, uses them all the while. */
    fun touched(down: Boolean) {
        touchedAt = now()
        if (down) release = release ?: keep() else release = release?.let { it(); null }
        if (rest.used()) bringsBack = down else if (!down) bringsBack = false
    }

    /* Until no finger has been at the buttons for a while: it may be about to press the same one again. */
    suspend fun leftAlone() {
        while (true) {
            if (release != null) snapshotFlow { inUse }.first { !it }
            val left = (touchedAt ?: return) + FINGER_MAY_RETURN_MILLIS - now()
            if (left <= 0) return
            delay(left)
        }
    }

    @Composable
    fun Rests() {
        val motion = LocalEffects.current.motion
        gone = animateFloatAsState(
            targetValue = if (shown) 0f else 1f,
            animationSpec = if (!motion) snap() else if (shown) CasaMotion.controlsCome else CasaMotion.controlsGo,
            label = "controlsRest",
        )
    }

    /* Whether the key is not for what has the focus, up to its release. */
    fun takes(key: Key, down: Boolean, act: (PlayerAction) -> Unit): Boolean {
        if (!down) return held.remove(key)
        val does = keyWhile(resting = rest.used(), remoteKeys[key])
        if (key in held) return true
        if (does !is RestingKey.Shows) return false
        held += key
        does.action?.let(act)
        return true
    }
}

private const val FINGER_MAY_RETURN_MILLIS = 3_000L

/* `value` once no finger can be about to press a button that it would move. */
@Composable
internal fun <T> PlayerControls?.onceLeftAlone(value: T): T {
    var held by remember { mutableStateOf(value) }
    LaunchedEffect(this, value) {
        this@onceLeftAlone?.leftAlone()
        held = value
    }
    return held
}

/* Null in a preview, where nothing rests. */
internal val LocalPlayerControls = staticCompositionLocalOf<PlayerControls?> { null }

/* Around now playing and all that opens over it: notes every use, and lets the controls rest. */
@Composable
fun RestingControls(rest: ControlsRest, playing: Boolean, panelOpen: Boolean, onKey: (PlayerAction) -> Unit, content: @Composable () -> Unit) {
    val shown = rest.shown.collectAsState()
    val controls = remember { PlayerControls(rest, shown) }
    val plays by rememberUpdatedState(playing)
    val panel by rememberUpdatedState(panelOpen)
    val explored by rememberExploredByTouch()
    LaunchedEffect(rest) { rest.watch(snapshotFlow { controlsMayRest(plays, inUse = panel || controls.inUse, exploredByTouch = explored) }) }
    controls.Rests()
    CompositionLocalProvider(LocalPlayerControls provides controls, LocalFocusShows provides controls.shown) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controls) {
                    awaitPointerEventScope {
                        while (true) controls.touched(down = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed })
                    }
                }
                .onPreviewKeyEvent { controls.takes(it.key, down = it.type == KeyEventType.KeyDown, onKey) },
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

/* On what goes while the controls rest. It takes no layer of its own: a layer would cut a focused button that has grown past
   it. */
@Composable
internal fun Modifier.restsWhenUnused(): Modifier {
    val controls = LocalPlayerControls.current ?: return this
    return this
        .graphicsLayer {
            alpha = 1f - smoothStep(controls.rests / CasaMotion.CONTROLS_GONE_BY)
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
   or the first key came after a finger), and it is not `elsewhere`, `target` takes it. What has it when the controls go has
   it still when they come back. */
@Composable
internal fun KeepsFocus(focused: Boolean, elsewhere: Boolean, target: FocusRequester) {
    val touch = byTouch()
    val window = LocalWindowInfo.current
    LaunchedEffect(focused, elsewhere, touch, target) {
        if (elsewhere || touch || focused) return@LaunchedEffect
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(FRAMES_BEFORE_FOCUS) { withFrameNanos { } }
        repeat(FRAMES_FOR_FOCUS) {
            if (target.tryRequestFocus()) return@LaunchedEffect
            withFrameNanos { }
        }
    }
}
