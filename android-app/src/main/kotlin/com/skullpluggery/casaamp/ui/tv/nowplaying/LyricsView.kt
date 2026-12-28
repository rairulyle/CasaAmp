package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import kotlinx.coroutines.delay
import kotlin.math.abs

private const val STEP_REPEAT_MILLIS = 200L
private val timingIconSize = 24.dp
private val timingTextWidth = 104.dp
private val timingRoom = TouchTarget + CasaSpace.small

/* Whether a remote or a finger is on the lyrics. */
@Stable
class LyricsUse {
    val lines = FocusRequester()
    val timing = FocusRequester()
    var focused by mutableStateOf(false)
    var touches by mutableIntStateOf(0)
    val touch: () -> Unit = { touches++ }
}

/* The lyrics with the control for their timing, which shows only while they are used. Focus goes `left` from the lines, and
   `up` and `right` from the control. */
@Composable
fun LyricsView(
    shown: LyricsShown,
    position: () -> Double,
    duration: Int?,
    controlsShown: State<Boolean>,
    arrangement: LyricsArrangement,
    use: LyricsUse,
    focusable: Boolean,
    left: FocusRequester,
    up: FocusRequester,
    right: FocusRequester,
    onSeek: ((seconds: Int) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(use.touches) {
        if (use.touches == 0) return@LaunchedEffect
        delay(LYRICS_USE_MILLIS)
        use.touches = 0
    }
    /* Lyrics that go while they have focus do not tell that it is gone. */
    DisposableEffect(use) { onDispose { use.focused = false } }
    val timing = shown.lyrics is Lyrics.Synced && timingShows(arrangement, controlsShown.value, use.focused, touched = use.touches > 0)
    Box(
        modifier = modifier
            .onFocusChanged { use.focused = it.hasFocus }
            .then(if (LocalWindowLayout.current.television) Modifier else Modifier.onLetGo(use.touch)),
    ) {
        LyricsPane(
            lyrics = shown.lyrics,
            position = position,
            duration = duration,
            controlsShown = controlsShown,
            arrangement = arrangement,
            modifier = Modifier.fillMaxSize().focusProperties { this.left = left },
            shiftMs = shown.shiftMs,
            use = use,
            focusable = focusable,
            onSeek = onSeek,
            topTaken = if (timing) timingRoom else 0.dp,
        )
        if (timing) {
            LyricsTiming(
                shiftMs = shown.shiftMs,
                onStep = shown.stepShift,
                use = use,
                right = right,
                modifier = Modifier.align(Alignment.TopEnd).focusProperties {
                    this.up = up
                    down = use.lines
                },
            )
        }
    }
}

/* Not when the finger comes down: the control would then hide the line under it before the tap is done. */
private fun Modifier.onLetGo(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Final).type == PointerEventType.Release) action()
    }
}

@Composable
private fun LyricsTiming(shiftMs: Int, onStep: (later: Boolean) -> Unit, use: LyricsUse, right: FocusRequester, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimingButton(Icons.Rounded.Remove, R.string.lyrics_earlier, { onStep(false) }, Modifier.focusRequester(use.timing).focusProperties { left = use.lines })
        Text(
            text = when {
                shiftMs == 0 -> stringResource(R.string.lyrics_timing)
                else -> stringResource(if (shiftMs > 0) R.string.lyrics_shift_later else R.string.lyrics_shift_earlier, abs(shiftMs) / 1_000f)
            },
            style = CasaType.body,
            color = CasaTheme.colors.text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.widthIn(min = timingTextWidth),
        )
        TimingButton(Icons.Rounded.Add, R.string.lyrics_later, { onStep(true) }, Modifier.focusProperties { this.right = right })
    }
}

@Composable
private fun TimingButton(icon: ImageVector, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier) = CasaIconButton(
    icon = icon,
    contentDescription = stringResource(label),
    onClick = onClick,
    size = TouchTarget,
    iconSize = timingIconSize,
    modifier = modifier,
    repeatIntervalMillis = STEP_REPEAT_MILLIS,
)
