package com.skullpluggery.casaamp.ui.tv.nowplaying

import android.graphics.ComposeShader
import android.graphics.PorterDuff
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.effects.ArtBackdrop
import com.skullpluggery.casaamp.ui.common.effects.WithPreviewArt
import com.skullpluggery.casaamp.ui.common.effects.previewArt
import com.skullpluggery.casaamp.ui.common.formatTime
import com.skullpluggery.casaamp.ui.common.qualityLabel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.tv.frame.ReconnectBanner
import com.skullpluggery.casaamp.ui.tv.frame.color
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.math.roundToInt

private const val COVER_WIDTH_FRACTION = 0.52f
private const val DETAILS_WIDTH_FRACTION = 0.46f
private const val RECORD_HEIGHT_FRACTION = 0.78f
private const val TITLE_MAX_LINES = 2
private const val TITLE_BLOCK_MAX_LINES = 3
private const val SHADE_START = 0.2f
private const val SHADE_FULL = 0.54f
private const val SHADE_FULL_ALPHA = 0.62f
private const val SHADE_BOTTOM_ALPHA = 0.72f
private const val SHADE_STOPS = 12
private const val SHADE_THIN_FROM = 0.46f
private const val SHADE_THIN_TO = 0.95f
private const val SHADE_THIN_ALPHA = 0.3f
private val messageMaxWidth = 480.dp
private val placeholderArtSize = 200.dp
private val badgeBorderWidth = 1.dp
private val badgePaddingVertical = 2.dp

private val revealOnlyKeys = setOf(
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.DirectionCenter,
    Key.Enter,
    Key.NumPadEnter,
)

class NowPlayingActions(
    val playPause: () -> Unit,
    val next: () -> Unit,
    val previous: () -> Unit,
    val skip: (Int) -> Unit,
    val toggleShuffle: () -> Unit,
    val cycleRepeat: () -> Unit,
)

@Composable
fun NowPlayingScreen(
    state: NowPlaying?,
    quality: StreamQualityInfo?,
    @StringRes noSpeaker: Int,
    message: PlaybackMessage?,
    reconnecting: Boolean,
    position: () -> Double,
    actions: NowPlayingActions,
    panelOpen: Boolean,
    onOpenQueue: (returnFocus: List<FocusRequester>) -> Unit,
    onOpenSpeakers: (returnFocus: List<FocusRequester>) -> Unit,
    onBack: () -> Unit,
    vinylMode: Boolean,
    controls: ControlsVisibility = rememberControlsVisibility(),
) {
    val track = state?.takeIf { it.title.isNotEmpty() }
    val screenFocus = remember { FocusRequester() }
    val firstControlFocus = remember { FocusRequester() }
    val speakerFocus = remember { FocusRequester() }
    val queueFocus = remember { FocusRequester() }
    val swallowed = remember { mutableSetOf<Key>() }

    BackHandler { if (controls.visible) controls.hide() else onBack() }
    InitialFocusEffect { screenFocus.requestFocus() }
    LaunchedEffect(panelOpen) { controls.hold(panelOpen) }
    LaunchedEffect(controls.visible) {
        when {
            !controls.visible -> screenFocus.requestFocus()
            track == null -> speakerFocus.requestFocus()
            else -> firstControlFocus.requestFocus()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                when {
                    event.key == Key.Back -> false
                    event.type == KeyEventType.KeyDown -> {
                        val revealing = !controls.visible
                        controls.poke()
                        when {
                            event.key in swallowed -> true
                            revealing && event.key in revealOnlyKeys -> swallowed.add(event.key)
                            else -> false
                        }
                    }
                    event.type == KeyEventType.KeyUp -> swallowed.remove(event.key)
                    else -> false
                }
            }
            .focusRequester(screenFocus)
            .focusable(),
    ) {
        if (track == null) {
            NothingPlaying(
                title = stringResource(if (state == null) noSpeaker else R.string.mini_nothing_playing),
                speakerName = state?.let { speakerLabel(it) }.orEmpty(),
                speakerAvailable = state?.speakerAvailable != false,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        val sideButtons: @Composable (Modifier) -> Unit = { placement ->
            AnimatedVisibility(
                visible = controls.visible,
                enter = fadeIn() + slideInHorizontally { it / 4 },
                exit = fadeOut() + slideOutHorizontally { it / 4 },
                modifier = placement,
            ) {
                SideButtons(
                    speakerName = state?.let { speakerLabel(it) } ?: stringResource(R.string.action_speakers),
                    speakerAvailable = state?.speakerAvailable != false,
                    modes = track?.takeIf { it.hasQueue }?.let { PlaybackModes(it.shuffle, it.repeat) },
                    showQueue = track == null || track.hasQueue,
                    speakerFocus = speakerFocus,
                    queueFocus = queueFocus,
                    onOpenSpeakers = { onOpenSpeakers(listOf(speakerFocus, screenFocus)) },
                    onToggleShuffle = actions.toggleShuffle,
                    onCycleRepeat = actions.cycleRepeat,
                    onOpenQueue = { onOpenQueue(listOf(queueFocus, speakerFocus, screenFocus)) },
                )
            }
        }
        if (track != null) {
            val sideFocus = if (track.hasQueue) queueFocus else speakerFocus
            val view = TrackView(track, quality, position, actions, controls.visible, firstControlFocus, sideFocus, message, sideButtons)
            if (vinylMode) view.VinylLayout() else view.CoverLayout()
        }
        if (track == null || !vinylMode) {
            sideButtons(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = CasaSpace.edgeHorizontal, bottom = CasaSpace.edgeVertical),
            )
        }
        Box(modifier = Modifier.align(Alignment.TopCenter)) { ReconnectBanner(visible = reconnecting) }
    }
}

/* What both arrangements show for a track. Cover and vinyl mode place the same pieces, so the focus
   order and the remote model are the same in both. */
private class TrackView(
    val track: NowPlaying,
    val quality: StreamQualityInfo?,
    val position: () -> Double,
    val actions: NowPlayingActions,
    val controlsVisible: Boolean,
    val playPauseFocus: FocusRequester,
    val sideFocus: FocusRequester,
    val message: PlaybackMessage?,
    val sideButtons: @Composable (Modifier) -> Unit,
)

@Composable
private fun TrackView.CoverLayout() {
    Box(modifier = Modifier.fillMaxSize()) {
        CoverArt(artUrl = track.artUrl(ArtSize.S1024), modifier = Modifier.fillMaxHeight().fillMaxWidth(COVER_WIDTH_FRACTION))
        Box(modifier = Modifier.fillMaxSize().textShade())
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(DETAILS_WIDTH_FRACTION)
                .padding(start = CasaSpace.edgeHorizontal, bottom = CasaSpace.edgeVertical),
        ) {
            Title()
            Spacer(modifier = Modifier.height(CasaSpace.medium))
            Playback()
        }
        Row(modifier = Modifier.fillMaxSize()) {
            Spacer(modifier = Modifier.fillMaxWidth(DETAILS_WIDTH_FRACTION))
            Message(
                modifier = Modifier
                    .align(Alignment.Bottom)
                    .padding(start = CasaSpace.large, bottom = CasaSpace.edgeVertical)
                    .height(TransportHeight),
            )
        }
    }
}

/* The right column is title, then the middle (the side buttons stand at its bottom right while the
   controls show; the lyrics pane will fill the rest), then the progress bar and transport. The message
   sits under the record, where nothing else can be. */
@Composable
private fun TrackView.VinylLayout() {
    val inset = recordInset()
    Box(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            VinylRecord(
                artUrl = track.artUrl(ArtSize.S1024),
                spinning = track.isPlaying,
                modifier = Modifier.padding(start = CasaSpace.edgeHorizontal).fillMaxHeight(RECORD_HEIGHT_FRACTION),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = CasaSpace.large, end = CasaSpace.edgeHorizontal, top = inset, bottom = CasaSpace.edgeVertical),
            ) {
                Title()
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    sideButtons(Modifier.align(Alignment.BottomEnd).padding(bottom = CasaSpace.medium))
                }
                Playback()
            }
        }
        Message(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = CasaSpace.edgeHorizontal, bottom = CasaSpace.edgeVertical)
                .height(inset - CasaSpace.edgeVertical),
        )
    }
}

/* The title starts level with the top of the record. */
@Composable
private fun recordInset(): Dp {
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return screenHeight * (1 - RECORD_HEIGHT_FRACTION) / 2
}

/* Black over the cover at a fraction of the screen's height. The title block's top is never above
   SHADE_FULL (three lines of title and subtitle over the progress bar and transport on a 540 dp screen
   start at 55%), and from there down the shade is at least 60% black even over pure white artwork. */
internal fun textShadeAlpha(heightFraction: Float): Float = when {
    heightFraction <= SHADE_START -> 0f
    heightFraction <= SHADE_FULL -> SHADE_FULL_ALPHA * smoothstep((heightFraction - SHADE_START) / (SHADE_FULL - SHADE_START))
    else -> SHADE_FULL_ALPHA + (SHADE_BOTTOM_ALPHA - SHADE_FULL_ALPHA) * (heightFraction - SHADE_FULL) / (1 - SHADE_FULL)
}

private fun smoothstep(t: Float) = t * t * (3 - 2 * t)

/* The shade is needed over the cover; toward the right it thins out, where the background's own shade
   already keeps text dark enough. One fill, the two gradients multiplied by the shader. */
private fun Modifier.textShade() = drawWithCache {
    val top = size.height * SHADE_START
    val heights = FloatArray(SHADE_STOPS + 1) { SHADE_START + (1 - SHADE_START) * it / SHADE_STOPS }
    val vertical = LinearGradientShader(
        from = Offset(0f, top),
        to = Offset(0f, size.height),
        colors = heights.map { CasaColors.textShade.copy(alpha = textShadeAlpha(it)) },
        colorStops = heights.map { (it - SHADE_START) / (1 - SHADE_START) },
    )
    val across = LinearGradientShader(
        from = Offset(size.width * SHADE_THIN_FROM, 0f),
        to = Offset(size.width * SHADE_THIN_TO, 0f),
        colors = listOf(Color.Black, Color.Black.copy(alpha = SHADE_THIN_ALPHA)),
    )
    val shade = ShaderBrush(ComposeShader(vertical, across, PorterDuff.Mode.DST_IN))
    onDrawBehind { drawRect(shade, topLeft = Offset(0f, top), size = Size(size.width, size.height - top)) }
}

/* Title and subtitle share three lines. Both subtitle lengths are composed, and the one that fits next to
   the measured title is placed in the same pass, so a new title never lays out twice. */
@Composable
private fun TrackView.Title() {
    Layout(
        content = {
            Text(
                text = track.title,
                style = CasaType.trackTitle,
                color = CasaColors.text,
                maxLines = TITLE_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.subtitle.isNotEmpty()) {
                (TITLE_BLOCK_MAX_LINES - 1 downTo 1).forEach { lines ->
                    Text(
                        text = track.subtitle,
                        style = CasaType.rowTitle,
                        color = CasaColors.textSecondary,
                        maxLines = lines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val title = measurables.first().measure(loose)
        val titleLines = (title.height / CasaType.trackTitle.lineHeight.toPx()).roundToInt().coerceIn(1, TITLE_MAX_LINES)
        val subtitle = measurables.getOrNull(titleLines)?.measure(loose)
        val width = maxOf(title.width, subtitle?.width ?: 0)
        layout(width, title.height + (subtitle?.height ?: 0)) {
            title.place(0, 0)
            subtitle?.place(0, title.height)
        }
    }
}

@Composable
private fun TrackView.Message(modifier: Modifier = Modifier) {
    Box(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.CenterStart) {
        message?.let {
            Text(
                text = stringResource(it.text),
                style = CasaType.body,
                color = it.tone.color,
                modifier = Modifier.widthIn(max = messageMaxWidth),
            )
        }
    }
}

@Composable
private fun TrackView.Playback() {
    val duration = track.duration?.takeIf { it > 0 }
    val elapsed = rememberPosition(position)
    val barFocus = remember { FocusRequester() }
    val seekable = controlsVisible && track.canSeek && duration != null
    if (duration != null) {
        ProgressBar(
            position = elapsed,
            duration = duration,
            seekable = seekable,
            onSkip = actions.skip,
            down = playPauseFocus,
            modifier = Modifier.focusRequester(barFocus),
        )
        Spacer(modifier = Modifier.height(CasaSpace.small))
    }
    TimeRow(
        track = track,
        quality = quality,
        elapsed = elapsed,
        duration = duration,
        controlsVisible = controlsVisible,
        playPauseFocus = playPauseFocus,
        up = if (seekable) barFocus else FocusRequester.Default,
        right = sideFocus,
        actions = actions,
    )
}

@Composable
private fun TimeRow(
    track: NowPlaying,
    quality: StreamQualityInfo?,
    elapsed: State<Double>,
    duration: Int?,
    controlsVisible: Boolean,
    playPauseFocus: FocusRequester,
    up: FocusRequester,
    right: FocusRequester,
    actions: NowPlayingActions,
) {
    Box(modifier = Modifier.fillMaxWidth().height(TransportHeight)) {
        if (duration != null) {
            ElapsedTime(position = elapsed, modifier = Modifier.align(Alignment.TopStart))
            Text(
                text = formatTime(duration.toDouble()),
                style = CasaType.timecode,
                color = CasaColors.textSecondary,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
        AnimatedContent(
            targetState = controlsVisible,
            transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
            contentAlignment = Alignment.TopCenter,
            label = "timeRowCentre",
            modifier = Modifier.align(Alignment.TopCenter),
        ) { visible ->
            if (visible) {
                Transport(
                    isPlaying = track.isPlaying,
                    hasQueue = track.hasQueue,
                    playPauseFocus = playPauseFocus,
                    up = up,
                    right = right,
                    onPrevious = actions.previous,
                    onPlayPause = actions.playPause,
                    onNext = actions.next,
                )
            } else {
                qualityLabel(quality)?.let { QualityBadge(it) }
            }
        }
    }
}

@Composable
private fun QualityBadge(label: String) {
    Text(
        text = label,
        style = CasaType.badge,
        color = CasaColors.textSecondary,
        modifier = Modifier
            .border(badgeBorderWidth, CasaColors.track, CasaSpace.pillShape)
            .padding(horizontal = CasaSpace.small, vertical = badgePaddingVertical),
    )
}

@Composable
private fun speakerLabel(state: NowPlaying): String =
    if (state.speakerAvailable) state.speakerName else stringResource(R.string.speaker_name_unavailable, state.speakerName)

@Composable
private fun NothingPlaying(title: String, speakerName: String, speakerAvailable: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        Artwork(url = null, modifier = Modifier.size(placeholderArtSize), shape = CasaSpace.largeArtShape)
        Spacer(modifier = Modifier.height(CasaSpace.medium))
        Text(text = title, style = CasaType.screenTitle, color = CasaColors.text, textAlign = TextAlign.Center)
        if (speakerName.isNotEmpty()) {
            Text(
                text = speakerName,
                style = CasaType.body,
                color = if (speakerAvailable) CasaColors.textSecondary else CasaColors.textTertiary,
            )
        }
    }
}

private val previewActions = NowPlayingActions({}, {}, {}, {}, {}, {})

private val previewTrack = previewNowPlaying.copy(
    shuffle = true,
    repeat = RepeatMode.ALL,
    audioFormat = AudioFormat(contentType = "flac", sampleRate = 48000, bitDepth = 24),
    imageUrl = "https://music.example.com/cover.png",
)

@Composable
private fun NowPlayingPreview(state: NowPlaying?, controlsVisible: Boolean, vinylMode: Boolean = false) = CasaAmpTheme {
    Box(modifier = Modifier.fillMaxSize()) {
        ArtBackdrop(art = previewArt(0x3730A3, 0xF97316), dim = 0.35f)
        WithPreviewArt {
            NowPlayingScreen(
            state = state,
            quality = StreamQualityInfo("FLAC", 48000, 24),
            noSpeaker = R.string.mini_no_speaker_available,
            message = null,
            reconnecting = false,
            position = { 55.0 },
            actions = previewActions,
            panelOpen = false,
            onOpenQueue = {},
            onOpenSpeakers = {},
            onBack = {},
            vinylMode = vinylMode,
            controls = rememberControlsVisibility(initiallyVisible = controlsVisible),
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingRestingPreview() = NowPlayingPreview(previewTrack, controlsVisible = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingControlsPreview() = NowPlayingPreview(previewTrack, controlsVisible = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingNothingPreview() =
    NowPlayingPreview(previewTrack.copy(title = "", subtitle = "", isPlaying = false), controlsVisible = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingExternalPreview() = NowPlayingPreview(
    previewTrack.copy(hasQueue = false, canSeek = false, queueId = null, audioFormat = null),
    controlsVisible = true,
)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylPreview() = NowPlayingPreview(previewTrack, controlsVisible = false, vinylMode = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun NowPlayingVinylControlsPreview() = NowPlayingPreview(previewTrack.copy(isPlaying = false), controlsVisible = true, vinylMode = true)
