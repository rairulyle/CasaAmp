package com.skullpluggery.casaamp.ui.tv.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.IndexStrip
import com.skullpluggery.casaamp.core.library.LetterIndex
import com.skullpluggery.casaamp.core.library.LetterStart
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.off
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.focusedByKeysOnly
import com.skullpluggery.casaamp.ui.common.IndexBarWidth
import com.skullpluggery.casaamp.ui.common.rememberKeyThrottle
import kotlin.math.abs
import kotlin.math.roundToInt

private val letterStyle = CasaType.badge.copy(fontSize = 12.sp, letterSpacing = 0.sp)
private const val LETTER_LINE = 1.172f
private val letterMost = 20.dp
private val dotRadius = 1.5.dp
private const val MISSING_ALPHA = 0.4f
private val bubbleSize = 64.dp
private val bubbleLetter = 32.dp

/* A swipe back from the screen's edge starts on the bar too, and by then has shown where it goes. */
private const val TOUCH_MEANT_MILLIS = 100L
private const val LETTER_REPEAT_MILLIS = 90L

/* The bar's letter while it is used: `at` is how far down the finger is, and null with keys. */
@Stable
private class IndexUse {
    var letter by mutableStateOf<String?>(null)
    var at by mutableStateOf<Float?>(null)
    var touched by mutableStateOf(false)
    var focused by mutableStateOf(false)
}

/* The letters of a list sorted by name, at its trailing edge: a finger on one, or Up and Down while it has focus, moves the
   list there. `current` is the letter of what the list shows, given
   the one picked last. `onOpen` is a key that goes into the list. */
@Composable
internal fun IndexBar(index: LetterIndex, current: (picked: String?) -> String?, onPick: (LetterStart) -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val use = remember { IndexUse() }
    val haptics = LocalHapticFeedback.current
    val throttle = rememberKeyThrottle(LETTER_REPEAT_MILLIS)
    val intoList = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Key.DirectionLeft else Key.DirectionRight
    val pick by rememberUpdatedState { letter: String ->
        index.startOf(letter)?.let {
            use.letter = it.letter
            onPick(it)
        }
        Unit
    }
    val beside = { forward: Boolean -> (use.letter ?: current(null))?.let { index.beside(it, forward) } }
    BoxWithConstraints(modifier = modifier.width(IndexBarWidth).fillMaxHeight()) {
        val density = LocalDensity.current
        val room = constraints.maxHeight.toFloat()
        val strip = remember(index, room, density) {
            with(density) { IndexStrip(index.letters.size, room, least = (letterStyle.fontSize * LETTER_LINE).toPx(), most = letterMost.toPx()) }
        }
        val shownStrip by rememberUpdatedState(strip)
        val shownIndex by rememberUpdatedState(index)
        Strip(
            index = index,
            strip = strip,
            use = use,
            modifier = Modifier
                .align(Alignment.Center)
                .width(IndexBarWidth)
                .height(with(density) { strip.length.toDp() })
                .adjustable(stringResource(R.string.library_index), index, at = { current(use.letter) }) { pick(it) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val finger = awaitMeant(down) ?: return@awaitEachGesture
                        val touch = { change: PointerInputChange ->
                            use.at = change.position.y
                            val letter = shownIndex.letters[shownStrip.letterAt(change.position.y)]
                            if (shownIndex.startOf(letter)?.letter != use.letter) {
                                pick(letter)
                                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            }
                            change.consume()
                        }
                        use.letter = null
                        use.touched = true
                        try {
                            touch(finger)
                            var pressed = finger.pressed
                            while (pressed) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                pressed = change?.pressed == true
                                if (change != null && pressed) touch(change)
                            }
                        } finally {
                            use.touched = false
                        }
                    }
                }
                .focusedByKeysOnly()
                .onFocusChanged {
                    if (it.isFocused && !use.focused) {
                        use.letter = current(use.letter)
                        use.at = null
                    }
                    use.focused = it.isFocused
                }
                .onKeyEvent { event ->
                    val down = event.type == KeyEventType.KeyDown
                    when (event.key) {
                        Key.DirectionDown -> true.also { if (throttle.accepts(event)) beside(true)?.let { pick(it) } }
                        Key.DirectionUp -> {
                            val above = beside(false)
                            if (throttle.accepts(event)) above?.let { pick(it) }
                            above != null || event.nativeKeyEvent.repeatCount > 0
                        }
                        intoList -> true.also { if (down) onOpen() }
                        /* On its release: what then has focus would take that for a press of its own. */
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> true.also { if (!down) onOpen() }
                        else -> false
                    }
                }
                .focusable(),
        )
        val letter = use.letter
        Bubble(letter, shown = use.touched || use.focused) {
            val center = (room - strip.length) / 2 + (use.at ?: strip.centerOf(index.letters.indexOf(letter).coerceAtLeast(0)))
            (center - bubbleSize.toPx() / 2).coerceIn(0f, (room - bubbleSize.toPx()).coerceAtLeast(0f)).roundToInt()
        }
    }
}

/* The finger once it is up, moves along the bar or rests on it; null when it goes across, or was taken for something else. */
private suspend fun AwaitPointerEventScope.awaitMeant(down: PointerInputChange): PointerInputChange? {
    var last = down
    var across = false
    withTimeoutOrNull(TOUCH_MEANT_MILLIS) {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            val moved = change?.let { it.position - down.position } ?: Offset.Zero
            across = change == null || change.isConsumed || (abs(moved.x) > viewConfiguration.touchSlop && abs(moved.x) > abs(moved.y))
            if (change != null) last = change
            if (across || !last.pressed || abs(moved.y) > viewConfiguration.touchSlop) break
        }
    }
    return last.takeUnless { across }
}

/* One element for a screen reader, whose steps go from letter to letter. */
private fun Modifier.adjustable(name: String, index: LetterIndex, at: () -> String?, onPick: (String) -> Unit): Modifier = semantics {
    val offered = index.letters.filter(index::offers)
    val now = offered.indexOf(at()).coerceAtLeast(0)
    contentDescription = name
    stateDescription = offered.getOrElse(now) { "" }
    progressBarRangeInfo = ProgressBarRangeInfo(now.toFloat(), 0f..offered.lastIndex.toFloat(), steps = (offered.size - 2).coerceAtLeast(0))
    setProgress { target ->
        val to = if (target > now) maxOf(target.roundToInt(), now + 1) else if (target < now) minOf(target.roundToInt(), now - 1) else now
        offered.getOrNull(to)?.takeIf { to != now }?.let(onPick) != null
    }
}

@Composable
private fun Strip(index: LetterIndex, strip: IndexStrip, use: IndexUse, modifier: Modifier) {
    val colors = CasaTheme.colors
    val lit by animateFloatAsState(if (use.touched || use.focused) 1f else 0f, label = "index bar")
    val measurer = rememberTextMeasurer(cacheSize = 64)
    Canvas(modifier = modifier) {
        val color = lerp(colors.textTertiary, colors.off, lit)
        strip.marks.forEachIndexed { mark, place ->
            val center = Offset(size.width / 2, strip.centerOfMark(mark))
            if (place == null) {
                drawCircle(color, dotRadius.toPx(), center, alpha = MISSING_ALPHA)
            } else {
                val letter = index.letters[place]
                val text = measurer.measure(letter, letterStyle)
                val chosen = lit > 0f && letter == use.letter
                drawText(
                    textLayoutResult = text,
                    color = if (chosen) lerp(color, colors.accent, lit) else color,
                    topLeft = center - Offset(text.size.width / 2f, text.size.height / 2f),
                    alpha = if (index.offers(letter)) 1f else MISSING_ALPHA,
                )
            }
        }
    }
}

@Composable
private fun Bubble(letter: String?, shown: Boolean, top: Density.() -> Int) {
    val visible by animateFloatAsState(if (shown && letter != null) 1f else 0f, label = "index letter")
    if (visible == 0f) return
    Box(
        modifier = Modifier
            .offset { IntOffset(-(bubbleSize + CasaSpace.medium).roundToPx(), top()) }
            .requiredSize(bubbleSize)
            .graphicsLayer { alpha = visible }
            .background(CasaTheme.colors.fillFocused, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val size = with(LocalDensity.current) { bubbleLetter.toSp() }
        Text(text = letter.orEmpty(), style = CasaType.rowTitle.copy(fontSize = size, lineHeight = size, textAlign = TextAlign.Center), color = CasaTheme.colors.text)
    }
}
