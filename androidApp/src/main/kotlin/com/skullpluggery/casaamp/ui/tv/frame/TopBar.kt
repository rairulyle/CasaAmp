package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ContentScroll
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination

private class Place(val item: BarItem, val destination: Destination, val icon: ImageVector, @StringRes val label: Int)

private val places = listOf(
    Place(BarItem.Home, Destination.Home, Icons.Rounded.Home, R.string.nav_home),
    Place(BarItem.Search, Destination.Search, Icons.Rounded.Search, R.string.nav_search),
    Place(BarItem.Library, Destination.Library, Icons.Rounded.LibraryMusic, R.string.nav_library),
)

/* The bar and the screen under it share focus through this: the bar lives above the navigation, so it keeps
   focus while the screen under it changes. */
@Stable
class FrameState {
    val requesters: Map<BarItem, FocusRequester> = BarItem.entries.associateWith { FocusRequester() }
    var focusedBarItem by mutableStateOf<BarItem?>(null)
        internal set
    var barHeight by mutableStateOf(CasaSpace.edgeVertical + BarItemHeight + BarGap)
        internal set
    var typing by mutableStateOf(false)

    /* A key is held: focus that moves now moves by the user's hand. */
    var movingByKey = false
    var keyPresses = 0

    /* The bar item a screen that opens next should leave focus on, instead of taking it into its content. */
    var pendingBarFocus: BarItem? = null

    val barFocused: Boolean get() = focusedBarItem != null

    /* The scroll of the screen in front, for what the root draws behind it: the hero fades as the screen's
       first row leaves. */
    var contentScroll by mutableStateOf<ContentScroll?>(null)

    fun focusBar(item: BarItem): Boolean = requesters.getValue(item).tryRequestFocus()

    fun takePendingBarFocus(): BarItem? = pendingBarFocus.also { pendingBarFocus = null }
}

val LocalFrame = staticCompositionLocalOf { FrameState() }

private val barGap = CasaSpace.large

/* Between the bar and the content under it: room for a focused item's ring and growth. */
val BarGap = CasaSpace.small
private val profileSize = BarItemHeight

/* Across the top of every browse screen, inside the overscan margins. It draws no surface of its own across
   the screen: only its items have fills. Up from a screen lands on the screen's own destination; Left and
   Right stop at the ends; Down goes back into the screen. */
@Composable
fun TopBar(
    section: Destination,
    track: NowPlaying?,
    tier: QualityTier?,
    speaker: Player?,
    @StringRes noSpeaker: Int,
    profileInitial: String,
    frame: FrameState,
    onPress: (BarItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = barItems(hasPlayer = track != null)
    val entry = barEntry(section)
    val handOver = focusWhenPlayerGoes(frame.focusedBarItem, hasPlayer = track != null)
    DisposableEffect(handOver) {
        handOver?.let { if (!frame.focusBar(it)) frame.focusedBarItem = null }
        onDispose {}
    }
    val wiring = { item: BarItem ->
        Modifier
            .focusRequester(frame.requesters.getValue(item))
            .onFocusChanged {
                if (it.isFocused) frame.focusedBarItem = item else if (frame.focusedBarItem == item) frame.focusedBarItem = null
            }
            .focusProperties {
                up = FocusRequester.Cancel
                left = target(barMove(items, item, BarKey.Left), frame)
                right = target(barMove(items, item, BarKey.Right), frame)
            }
    }
    /* The destinations stand in the middle of the screen whatever is beside them, so they never move when
       the compact player comes or goes; the groups at the sides are sized to stay clear of them. */
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = CasaSpace.edgeHorizontal, end = CasaSpace.edgeHorizontal, top = CasaSpace.edgeVertical)
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up) frame.focusBar(entry)
                }
            }
            .focusGroup(),
    ) {
        if (track != null) {
            MiniPlayer(track = track, tier = tier, onOpen = { onPress(BarItem.Player) }, modifier = Modifier.align(Alignment.CenterStart).then(wiring(BarItem.Player)))
        }
        Row(modifier = Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
            places.forEach { place ->
                CasaPill(
                    text = stringResource(place.label),
                    icon = place.icon,
                    selected = place.destination == section,
                    colors = CasaFocus.overArt(current = place.destination == section),
                    onClick = { onPress(place.item) },
                    modifier = wiring(place.item),
                )
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(barGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpeakerButton(
                speaker = speaker,
                playing = track?.isPlaying == true,
                noSpeaker = noSpeaker,
                onClick = { onPress(BarItem.Speakers) },
                modifier = wiring(BarItem.Speakers),
            )
            Profile(initial = profileInitial, current = section == Destination.Settings, onClick = { onPress(BarItem.Profile) }, modifier = wiring(BarItem.Profile))
        }
    }
}

private fun target(move: BarMove, frame: FrameState): FocusRequester = when (move) {
    is BarMove.To -> frame.requesters.getValue(move.item)
    BarMove.Content -> FocusRequester.Default
    BarMove.Stay -> FocusRequester.Cancel
}

/* The first letter of the user's name in a circle; Settings sit behind it. */
@Composable
private fun Profile(initial: String, current: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.nav_settings)
    Surface(
        onClick = onClick,
        modifier = modifier.size(profileSize).semantics {
            contentDescription = label
            selected = current
        },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = CasaFocus.overArt(current = current),
        border = CasaFocus.border(CircleShape, resting = if (current) CasaFocus.edge(CircleShape) else Border.None),
        scale = CasaFocus.scale,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(text = initial, style = CasaType.rowTitle)
        }
    }
}

fun profileInitial(username: String): String = username.trim().firstOrNull()?.uppercaseChar()?.toString().orEmpty()

// Opaque: it lies over the hero, whatever artwork is there.
@Composable
fun ReconnectBanner(visible: Boolean) {
    AnimatedVisibility(visible = visible, enter = expandVertically(), exit = shrinkVertically()) {
        Text(
            text = stringResource(R.string.frame_reconnecting),
            style = CasaType.caption,
            color = CasaTheme.colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .background(CasaTheme.colors.overArtCurrent)
                .padding(vertical = CasaSpace.small),
        )
    }
}

@Composable
private fun TopBarPreview(spec: ThemeSpec, section: Destination, track: NowPlaying?, speaker: Player? = previewSpeaker, reconnecting: Boolean = false) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxWidth().height(previewHeight)) {
                ThemedBackdrop(browsing = true)
                Column {
                    ReconnectBanner(visible = reconnecting)
                    TopBar(
                        section = section,
                        track = track,
                        tier = QualityTier.LOSSLESS.takeIf { track != null },
                        speaker = speaker,
                        noSpeaker = R.string.mini_no_speakers,
                        profileInitial = profileInitial("listener"),
                        frame = FrameState(),
                        onPress = {},
                    )
                }
            }
        }
    }
}

private val previewHeight: Dp = 120.dp

@Preview(widthDp = 960)
@Composable
private fun TopBarHomeGlassPreview() = TopBarPreview(Themes.glass, Destination.Home, previewNowPlaying)

@Preview(widthDp = 960)
@Composable
private fun TopBarSearchDynamicPreview() = TopBarPreview(Themes.dynamic, Destination.Search, previewNowPlaying.copy(isPlaying = false))

@Preview(widthDp = 960)
@Composable
private fun TopBarLibraryNothingQueuedGlassPreview() = TopBarPreview(Themes.glass, Destination.Library, track = null)

@Preview(widthDp = 960)
@Composable
private fun TopBarSettingsNoSpeakerDynamicPreview() = TopBarPreview(Themes.dynamic, Destination.Settings, track = null, speaker = null)

@Preview(widthDp = 960)
@Composable
private fun TopBarReconnectingGlassPreview() = TopBarPreview(Themes.glass, Destination.Home, previewNowPlaying, reconnecting = true)
