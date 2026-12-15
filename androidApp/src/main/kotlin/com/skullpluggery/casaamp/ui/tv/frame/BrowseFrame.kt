package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private enum class FrameArea { Content, MiniPlayer, Rail }

private const val CONTENT_FOCUS_POLL_MILLIS = 100L
private const val CONTENT_FOCUS_GIVE_UP_MILLIS = 5_000L
private val directionKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)

/* Each destination composes its own frame, so the area that last had focus is saved with the
   destination: coming back from Now Playing puts focus on the mini-player again. A destination
   starts in its content, or the mini-player when the content has nothing to focus; one left from the
   rail starts in its content too. `onNavigate` returns whether it went anywhere.
   Focus that leaves the content without a D-pad move was pushed out: the focused element was replaced
   (a list by a message, a Retry by a skeleton) and focus fell to the rail or the mini-player. Like a
   first focus that found nothing in the content, it goes back into the content once there is something
   there to focus, unless the user presses a key first or 5 seconds pass; it waits while the window has no focus. */
@Composable
fun BrowseFrame(
    current: Destination,
    onNavigate: (Destination) -> Boolean,
    banner: @Composable () -> Unit,
    miniPlayer: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    var focusedArea by rememberSaveable { mutableStateOf(FrameArea.Content) }
    val railFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val miniPlayerFocus = remember { FocusRequester() }

    var movingByKey by remember { mutableStateOf(false) }
    var awaitingContent by remember { mutableStateOf(false) }
    val onAreaFocused = { area: FrameArea ->
        if (focusedArea == FrameArea.Content && area != FrameArea.Content && !movingByKey) awaitingContent = true
        if (area == FrameArea.Content) awaitingContent = false
        focusedArea = area
    }

    InitialFocusEffect {
        val requesters = mapOf(FrameArea.Rail to railFocus, FrameArea.Content to contentFocus, FrameArea.MiniPlayer to miniPlayerFocus)
        val first = if (focusedArea == FrameArea.Rail) FrameArea.Content else focusedArea
        (listOf(first) + FrameArea.entries).firstOrNull { requesters.getValue(it).requestFocus() }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(awaitingContent, windowFocused) {
        if (!awaitingContent || !windowFocused) return@LaunchedEffect
        withTimeoutOrNull(CONTENT_FOCUS_GIVE_UP_MILLIS) {
            while (!contentFocus.requestFocus()) delay(CONTENT_FOCUS_POLL_MILLIS)
        }
        awaitingContent = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                when (event.type) {
                    KeyEventType.KeyDown -> {
                        awaitingContent = false
                        movingByKey = event.key in directionKeys
                    }
                    KeyEventType.KeyUp -> movingByKey = false
                }
                false
            },
    ) {
        banner()
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxSize().padding(start = RailCollapsedWidth)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = CasaSpace.edgeVertical, end = CasaSpace.edgeHorizontal)
                        .focusRestorer()
                        .area(FrameArea.Content, contentFocus, onAreaFocused),
                ) {
                    content()
                }
                Box(
                    modifier = Modifier
                        .padding(top = CasaSpace.medium, end = CasaSpace.edgeHorizontal, bottom = CasaSpace.edgeVertical)
                        .area(FrameArea.MiniPlayer, miniPlayerFocus, onAreaFocused),
                ) {
                    miniPlayer()
                }
            }
            SideRail(
                current = current,
                onNavigate = { if (!onNavigate(it)) contentFocus.requestFocus() },
                selectedFocus = railFocus,
                modifier = Modifier.onFocusChanged { if (it.hasFocus) onAreaFocused(FrameArea.Rail) },
            )
        }
    }
}

private fun Modifier.area(area: FrameArea, focus: FocusRequester, onFocused: (FrameArea) -> Unit) =
    onFocusChanged { if (it.hasFocus) onFocused(area) }.focusRequester(focus).focusGroup()

@Composable
fun ReconnectBanner(visible: Boolean) {
    AnimatedVisibility(visible = visible, enter = expandVertically(), exit = shrinkVertically()) {
        Text(
            text = stringResource(R.string.frame_reconnecting),
            style = CasaType.caption,
            color = CasaColors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(CasaColors.glassFocused)
                .padding(vertical = CasaSpace.small),
        )
    }
}

@Composable
private fun FramePreview(reconnecting: Boolean, speakerFound: Boolean = true, playing: Boolean = true) {
    CasaAmpTheme {
        BrowseFrame(
            current = Destination.Home,
            onNavigate = { false },
            banner = { ReconnectBanner(visible = reconnecting) },
            miniPlayer = {
                MiniPlayer(
                    nowPlaying = previewNowPlaying.takeIf { speakerFound && playing },
                    speaker = previewSpeaker.takeIf { speakerFound },
                    noSpeaker = R.string.mini_no_speakers,
                    message = null,
                    onOpen = {},
                    onPlayPause = {},
                    onOpenSpeakers = {},
                )
            },
            content = {},
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun FramePlayingPreview() = FramePreview(reconnecting = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun FrameNothingPlayingPreview() = FramePreview(reconnecting = false, playing = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun FrameNoSpeakerPreview() = FramePreview(reconnecting = false, speakerFound = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun FrameReconnectingPreview() = FramePreview(reconnecting = true)
