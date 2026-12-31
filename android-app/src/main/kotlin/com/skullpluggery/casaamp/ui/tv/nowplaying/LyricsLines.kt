package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.skullpluggery.casaamp.core.lyrics.LyricLine
import com.skullpluggery.casaamp.core.lyrics.currentLineIndex
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val NO_LINE = -1
private const val TICK_MILLIS = 250L
private const val LINE_REPEAT_MILLIS = 120L
internal const val LYRICS_USE_MILLIS = 5_000L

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

internal enum class LyricsKey { PreviousLine, NextLine, Seek }

/* What a key does while the lines have focus; null leaves it to the focus search. */
internal fun lyricsKeyOf(key: Key, canSeek: Boolean): LyricsKey? = when (key) {
    Key.DirectionUp -> LyricsKey.PreviousLine.takeIf { canSeek }
    Key.DirectionDown -> LyricsKey.NextLine.takeIf { canSeek }
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> LyricsKey.Seek.takeIf { canSeek }
    else -> null
}

internal fun movedLine(from: Int, by: Int, count: Int): Int = (from + by).coerceIn(0, count - 1)

@Composable
internal fun Modifier.linesByKeys(state: LinesState, count: Int, onFocus: (Boolean) -> Unit, canSeek: Boolean, seekTo: (Int) -> Unit): Modifier {
    val throttle = rememberKeyThrottle(LINE_REPEAT_MILLIS)
    val takesFocus = !byTouch()
    return this
        .onFocusChanged {
            onFocus(it.isFocused)
            if (!it.isFocused) state.leave()
        }
        .focusProperties { canFocus = takesFocus }
        .onKeyEvent { event ->
            val action = lyricsKeyOf(event.key, canSeek) ?: return@onKeyEvent false
            val pressed = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
            when (action) {
                LyricsKey.PreviousLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = -1, count), seeks = false)
                LyricsKey.NextLine -> if (throttle.accepts(event)) state.choose(movedLine(state.centre, by = 1, count), seeks = false)
                LyricsKey.Seek -> if (pressed) seekTo(state.centre.coerceAtLeast(0))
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
