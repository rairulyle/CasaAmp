package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlin.math.abs
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val NO_LINE = -1
private const val TICK_MILLIS = 250L
private const val LINE_REPEAT_MILLIS = 120L
private const val STEP_REPEAT_MILLIS = 200L
internal const val LYRICS_USE_MILLIS = 5_000L
private val timingIconSize = 24.dp
private val timingTextWidth = 104.dp

/* Whether a remote or a finger is on the lyrics. */
@Stable
class LyricsUse {
    val lines = FocusRequester()
    val timing = FocusRequester()
    var focused by mutableStateOf(false)
    var linesFocused by mutableStateOf(false)
    var timingFocused by mutableStateOf(false)
    var touches by mutableIntStateOf(0)
    val touch: () -> Unit = { touches++ }
    val active: Boolean get() = focused || touches > 0
}

/* The line the lyrics are at. */
@Stable
internal class LinesState {
    var current by mutableIntStateOf(NO_LINE)

    /* The line a listener moved to or asked for, which holds the lyrics until they follow the song again. */
    var chosen by mutableStateOf<Int?>(null)
        private set
    private var sought by mutableStateOf(false)

    /* Moved to with the keys, and not to go there in the song. */
    val looksAround: Boolean get() = chosen != null && !sought
    val centre: Int get() = chosen ?: current

    fun choose(line: Int, seeks: Boolean) {
        chosen = line
        sought = seeks
    }

    fun follow() {
        chosen = null
        sought = false
    }

    fun leave() {
        if (!sought) follow()
    }

    /* A line sought holds until the song is there: the player answers late, and starts up to a second before it. */
    suspend fun followAgain() = snapshotFlow { chosen to sought }.collectLatest { (line, asked) ->
        if (line == null) return@collectLatest
        withTimeoutOrNull(LYRICS_USE_MILLIS) { if (asked) snapshotFlow { current }.first { it == line } else awaitCancellation() }
        follow()
    }
}

internal enum class LyricsKey { PreviousLine, NextLine, Seek, Timing }

/* What a key does while the lines have focus; null leaves it to the focus search. */
internal fun lyricsKeyOf(key: Key, canSeek: Boolean): LyricsKey? = when (key) {
    Key.DirectionRight -> LyricsKey.Timing
    Key.DirectionUp -> LyricsKey.PreviousLine.takeIf { canSeek }
    Key.DirectionDown -> LyricsKey.NextLine.takeIf { canSeek }
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> LyricsKey.Seek.takeIf { canSeek }
    else -> null
}

internal fun movedLine(from: Int, by: Int, count: Int): Int = (from + by).coerceIn(0, count - 1)

@Composable
internal fun Modifier.linesByKeys(state: LinesState, count: Int, use: LyricsUse, canSeek: Boolean, seekTo: (Int) -> Unit): Modifier {
    val throttle = rememberKeyThrottle(LINE_REPEAT_MILLIS)
    val takesFocus = !byTouch()
    return this
        .onFocusChanged {
            use.linesFocused = it.isFocused
            if (!it.isFocused) state.leave()
        }
        .focusRequester(use.lines)
        .focusProperties { canFocus = takesFocus }
        .onKeyEvent { event ->
            val action = lyricsKeyOf(event.key, canSeek) ?: return@onKeyEvent false
            val pressed = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
            when (action) {
                LyricsKey.PreviousLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = -1, count), seeks = false)
                LyricsKey.NextLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = 1, count), seeks = false)
                LyricsKey.Seek -> if (pressed) seekTo(state.centre.coerceAtLeast(0))
                LyricsKey.Timing -> if (pressed) use.timing.tryRequestFocus()
            }
            true
        }
        .focusable()
}

/* The only reader of the position: it writes the current line four times a second, and a write that changes nothing
   invalidates nothing. */
@Composable
internal fun FollowPosition(state: LinesState, lines: List<LyricLine>, shiftMs: Int, position: () -> Double) {
    LaunchedEffect(state, lines, shiftMs, position) {
        while (true) {
            state.current = currentLineIndex(lines, (position() * 1000).toLong(), shiftMs)
            delay(TICK_MILLIS)
        }
    }
}

/* Not when the finger comes down: the control would then hide the line under it before the tap is done. */
internal fun Modifier.onLetGo(action: () -> Unit): Modifier = pointerInput(action) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Final).type == PointerEventType.Release) action()
    }
}

@Composable
internal fun LyricsTiming(shiftMs: Int, onStep: (later: Boolean) -> Unit, use: LyricsUse, right: FocusRequester, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.onFocusChanged { use.timingFocused = it.hasFocus }.background(CasaTheme.colors.overArtCurrent, CasaTheme.shapes.pill),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimingButton(AppIcons.Remove, R.string.lyrics_earlier, { onStep(false) }, Modifier.focusRequester(use.timing).focusProperties { left = use.lines })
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
        TimingButton(AppIcons.Add, R.string.lyrics_later, { onStep(true) }, Modifier.focusProperties { this.right = right })
    }
}

@Composable
private fun TimingButton(icon: AppIcon, @StringRes label: Int, onClick: () -> Unit, modifier: Modifier) = CasaIconButton(
    icon = icon,
    contentDescription = stringResource(label),
    onClick = onClick,
    size = TouchTarget,
    iconSize = timingIconSize,
    modifier = modifier,
    repeatIntervalMillis = STEP_REPEAT_MILLIS,
)
