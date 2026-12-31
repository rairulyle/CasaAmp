package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val OPEN_MILLIS = 5_000L
private const val STEP_REPEAT_MILLIS = 200L
private val pillHeight = 40.dp
private val glyphSize = 18.dp
private val stepGlyphSize = 20.dp
private val resetGlyphSize = 14.dp
private val dotSize = 5.dp
private val valueWidth = 84.dp

/* Whether the timing's button is open into its two steps. */
@Stable
internal class TimingState {
    var open by mutableStateOf(false)
        private set
    private var uses by mutableIntStateOf(0)
    private var pressedHere = false

    fun toggle() {
        open = !open
    }

    fun close() {
        open = false
    }

    fun used() {
        uses++
    }

    fun pressed() {
        pressedHere = true
        used()
    }

    /* After `pressed`, where the press was on the control itself. */
    fun pressedAnywhere() {
        if (!pressedHere) close()
        pressedHere = false
    }

    suspend fun closesUnused(millis: Long) = snapshotFlow { open to uses }.collectLatest { (isOpen, _) ->
        if (!isOpen) return@collectLatest
        delay(millis)
        close()
    }
}

/* Whether a key makes the lyrics later or earlier while the timing is open; null leaves it to the focus. */
internal fun timingKeyLater(key: Key): Boolean? = when (key) {
    Key.DirectionLeft -> false
    Key.DirectionRight -> true
    else -> null
}

internal class ShiftText(@param:StringRes val value: Int, @param:StringRes val spoken: Int, val seconds: Float)

/* Null where the lyrics keep the times they came with. */
internal fun shiftText(shiftMs: Int): ShiftText? = when {
    shiftMs > 0 -> ShiftText(R.string.lyrics_shift_plus, R.string.lyrics_shift_later, shiftMs / 1_000f)
    shiftMs < 0 -> ShiftText(R.string.lyrics_shift_minus, R.string.lyrics_shift_earlier, abs(shiftMs) / 1_000f)
    else -> null
}

@Composable
internal fun TimingCloses(timing: TimingState, track: Any?) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(timing, track) {
        timing.close()
        timing.closesUnused(accessibility?.calculateRecommendedTimeoutMillis(OPEN_MILLIS, containsControls = true) ?: OPEN_MILLIS)
    }
}

/* Around the page: a press beside the open timing closes it. */
internal fun Modifier.closesTiming(timing: TimingState): Modifier = pointerInput(timing) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Final).type == PointerEventType.Press) timing.pressedAnywhere()
    }
}

/* On the lines, where such a press would otherwise go to another place in the song. */
internal fun Modifier.stillWhileTiming(timing: TimingState): Modifier = pointerInput(timing) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (timing.open && event.type == PointerEventType.Press) event.changes.forEach { it.consume() }
        }
    }
}

/* A quiet button that opens in its place into the steps that move the lyrics against the song. It is one stop for the keys,
   as the volume is: OK opens and closes it, and Left and Right move the lyrics meanwhile. */
@Composable
internal fun LyricsTiming(shiftMs: Int, timing: TimingState, onStep: (later: Boolean) -> Unit, onReset: () -> Unit, modifier: Modifier = Modifier) {
    val motion = LocalEffects.current.motion
    val throttle = rememberKeyThrottle(STEP_REPEAT_MILLIS)
    val name = stringResource(R.string.lyrics_timing)
    val spoken = shiftText(shiftMs)?.let { stringResource(it.spoken, it.seconds) }
    val fill by animateColorAsState(buttonFill().let { if (timing.open) it else it.copy(alpha = 0f) }, if (motion) CasaMotion.destinationLights() else snap(), label = "timingFill")
    val step = { later: Boolean ->
        timing.used()
        onStep(later)
    }
    CasaSurface(
        onClick = timing::toggle,
        pressable = !timing.open,
        modifier = modifier
            .okOrLooks(timing::toggle)
            .onFocusChanged { if (!it.isFocused) timing.close() }
            .onPreviewKeyEvent { event ->
                val later = timingKeyLater(event.key)?.takeIf { timing.open } ?: return@onPreviewKeyEvent false
                /* A held key stops at zero, which would be hard to hit in passing. */
                val stops = shiftMs == 0 && event.nativeKeyEvent.repeatCount > 0
                if (!stops && throttle.accepts(event)) step(later)
                true
            }
            .pointerInput(timing) {
                awaitPointerEventScope {
                    while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) timing.pressed()
                }
            }
            .semantics {
                contentDescription = name
                spoken?.let { stateDescription = it }
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = fill),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        AnimatedContent(
            targetState = timing.open,
            contentAlignment = Alignment.Center,
            transitionSpec = {
                if (!motion) {
                    (EnterTransition.None togetherWith ExitTransition.None).using(null)
                } else {
                    (fadeIn(CasaMotion.pageFades) togetherWith fadeOut(CasaMotion.wordsGo)).using(SizeTransform(clip = false) { _, _ -> CasaMotion.rowMakesRoom })
                }
            },
            label = "lyricsTiming",
        ) { open ->
            if (open) TimingSteps(shiftMs, step, onReset) else TimingGlyph(shifted = shiftMs != 0)
        }
    }
}

@Composable
private fun TimingGlyph(shifted: Boolean) = Box(modifier = Modifier.size(TouchTarget, pillHeight), contentAlignment = Alignment.Center) {
    CasaIcon(icon = AppIcons.Delay, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(glyphSize))
    if (shifted) Box(modifier = Modifier.offset(x = glyphSize * 0.6f, y = -glyphSize * 0.5f).size(dotSize).background(CasaTheme.colors.accent, CasaTheme.shapes.pill))
}

@Composable
private fun TimingSteps(shiftMs: Int, onStep: (later: Boolean) -> Unit, onReset: () -> Unit) {
    val value = shiftText(shiftMs)?.let { stringResource(it.value, it.seconds) } ?: stringResource(R.string.lyrics_shift_none)
    val resets = shiftMs != 0 && showsPointerControls()
    Row(modifier = Modifier.height(pillHeight), verticalAlignment = Alignment.CenterVertically) {
        TimingStep(AppIcons.Remove, R.string.lyrics_earlier) { onStep(false) }
        Row(
            modifier = Modifier.height(pillHeight).widthIn(min = valueWidth).then(if (resets) Modifier.pressedAs(stringResource(R.string.lyrics_timing_reset), onReset) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small / 2, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChangingText(text = value, style = CasaType.timecode, color = CasaTheme.colors.text, maxLines = 1)
            if (resets) CasaIcon(icon = AppIcons.Refresh, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(resetGlyphSize))
        }
        TimingStep(AppIcons.Add, R.string.lyrics_later) { onStep(true) }
    }
}

@Composable
private fun TimingStep(icon: AppIcon, @StringRes label: Int, onStep: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(modifier = Modifier.size(TouchTarget, pillHeight).pressedAs(stringResource(label), onStep, interactions), contentAlignment = Alignment.Center) {
        CasaIcon(icon = icon, contentDescription = null, tint = CasaTheme.colors.text, modifier = Modifier.givesWay(interactions).size(stepGlyphSize))
    }
}

@Composable
private fun Modifier.pressedAs(name: String, onPress: () -> Unit, interactions: MutableInteractionSource = remember { MutableInteractionSource() }): Modifier =
    tappable(interactions, enabled = true, onPress).semantics(mergeDescendants = true) {
        role = Role.Button
        contentDescription = name
        onClick {
            onPress()
            true
        }
    }
