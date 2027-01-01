package com.skullpluggery.casaamp.ui.tv.frame

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.ContentScroll
import com.skullpluggery.casaamp.ui.common.LocalContentScroll
import com.skullpluggery.casaamp.ui.common.LocalUnderBars
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.UnderBars
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val CONTENT_FOCUS_POLL_MILLIS = 100L
private const val CONTENT_FOCUS_GIVE_UP_MILLIS = 5_000L

/* Under the title and the buttons that stand over a page on nothing of their own, it ends; under a bar it goes on. A keyboard
   lies over the bars at the bottom, and the page ends above it. */
internal fun underBars(layout: WindowLayout, topBar: Dp, bottomBars: Dp, keyboard: Boolean) =
    UnderBars(top = if (layout.sectionsBelow) 0.dp else topBar, bottom = if (keyboard) 0.dp else bottomBars)

/* A browse screen under the top bar. Opening it puts focus in its content, unless the bar opened it, in which
   case focus stays on the bar until Down. Back follows `backAction`: the content's list reports whether it is
   scrolled through `LocalContentScroll`.
   Focus that leaves the content without a key, and not for the bar, was pushed out: the focused element was
   replaced (a list by a message, a Retry by a skeleton). Like a first focus that found nothing in the content,
   it goes back into the content once there is something there to focus, unless the user presses a key first or
   5 seconds pass; it waits while the window has no focus. A panel opened from the content (`covered`) keeps the focus it
   took from there until it closes. Coming out from under now playing (`underPlayer`) it takes focus back like a page that
   opens. */
@Composable
fun BrowseFrame(
    screen: Destination,
    section: Destination,
    onGoHome: () -> Unit,
    onTop: () -> Boolean,
    covered: Boolean = false,
    underPlayer: Boolean = false,
    content: @Composable () -> Unit,
) {
    val frame = LocalFrame.current
    val contentFocus = remember { FocusRequester() }
    val scroll = remember { ContentScroll() }
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    val entry = barEntry(section)
    val layout = LocalWindowLayout.current
    val touch = byTouch()
    val inFront = onTop()
    DisposableEffect(frame, scroll, inFront) {
        if (inFront) {
            frame.content = scroll
            frame.underBar = contentFocus
        }
        onDispose {
            if (frame.content === scroll) frame.content = null
            if (frame.underBar === contentFocus) frame.underBar = null
        }
    }
    var contentFocused by remember { mutableStateOf(false) }
    var awaitingContent by remember { mutableStateOf(false) }
    var toBar by remember { mutableStateOf(false) }
    var takenByPanel by remember { mutableStateOf(false) }
    LaunchedEffect(covered) {
        if (covered || !takenByPanel) return@LaunchedEffect
        takenByPanel = false
        awaitingContent = !contentFocused
    }
    val focusBar = {
        toBar = true
        frame.focusBar(entry)
    }

    val takeFocus = {
        val pending = frame.takePendingBarFocus()
        if (!(pending != null && frame.focusBar(pending)) && !contentFocus.tryRequestFocus()) {
            awaitingContent = true
            focusBar()
        }
    }
    InitialFocusEffect { if (!underPlayer) takeFocus() }
    var wasUnderPlayer by remember { mutableStateOf(underPlayer) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(underPlayer) {
        if (wasUnderPlayer && !underPlayer && !touch) takeFocus()
        wasUnderPlayer = underPlayer
    }
    LaunchedEffect(awaitingContent, windowFocused, touch) {
        if (touch) awaitingContent = false
        if (!awaitingContent || !windowFocused) return@LaunchedEffect
        val presses = frame.keyPresses
        withTimeoutOrNull(CONTENT_FOCUS_GIVE_UP_MILLIS) {
            while (onTop() && frame.keyPresses == presses && !contentFocus.tryRequestFocus()) delay(CONTENT_FOCUS_POLL_MILLIS)
        }
        awaitingContent = false
    }

    val action by remember(screen, touch) { derivedStateOf { backAction(screen, onBar = frame.barFocused, scrolled = scroll.scrolled, touch = touch) } }
    BackHandler(enabled = !underPlayer && action != BackAction.GoBack && action != BackAction.Leave) {
        when (action) {
            BackAction.ToTopAndBar -> {
                scroll.jumpedToTop = contentEntry(afterJumpToTop = true) == ContentEntry.FirstRow
                focusBar()
                scope.launch { scroll.target?.toTop(animated = motion) }
            }
            BackAction.FocusBar -> focusBar()
            BackAction.GoHome -> {
                frame.pendingBarFocus = BarItem.Home
                onGoHome()
                frame.focusBar(BarItem.Home)
            }
            BackAction.GoBack, BackAction.Leave -> Unit
        }
    }

    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val keyboard by remember(density, ime) { derivedStateOf { with(density) { ime.getBottom(this).toDp() } > frame.bottomBarHeight } }
    val under = underBars(layout, frame.barHeight, frame.bottomBarHeight, keyboard)
    CompositionLocalProvider(LocalContentScroll provides scroll, LocalUnderBars provides under) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = frame.barHeight, start = layout.edges.start, end = layout.edges.end)
                .then(if (layout.television) Modifier else Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets(bottom = frame.bottomBarHeight))))
                .onFocusChanged {
                    if (pushedOut(lostFocus = contentFocused && !it.hasFocus, byKey = frame.movingByKey, toBar = toBar, onTop = onTop(), touch = touch)) {
                        if (covered) takenByPanel = true else awaitingContent = true
                    }
                    if (it.hasFocus) {
                        awaitingContent = false
                        toBar = false
                        scroll.jumpedToTop = false
                    }
                    contentFocused = it.hasFocus
                    if (onTop()) frame.contentFocused = it.hasFocus
                }
                .focusRequester(contentFocus)
                .then(if (scroll.jumpedToTop) Modifier else Modifier.focusRestorer())
                .focusGroup(),
        ) {
            content()
        }
    }
}
