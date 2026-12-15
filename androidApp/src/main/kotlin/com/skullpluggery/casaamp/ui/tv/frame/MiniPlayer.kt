package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

/* What the emulator frame route (scripts/tv-frames.sh) looks for before it presses OK. */
const val MINI_PLAYER_TAG = "mini-player"
private val barHeight = 80.dp
private val artSize = 56.dp
private val speakerMaxWidth = 240.dp
private val stateDotSize = 8.dp
private val playPauseIconSize = 36.dp
private val speakerIconSize = 20.dp

internal val MessageTone.color: Color
    @Composable get() = when (this) {
        MessageTone.Error -> CasaTheme.colors.error
        MessageTone.Info -> CasaTheme.colors.textSecondary
    }

@Composable
fun MiniPlayer(
    nowPlaying: NowPlaying?,
    speaker: Player?,
    @StringRes noSpeaker: Int,
    message: PlaybackMessage?,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onOpenSpeakers: (returnFocus: FocusRequester) -> Unit,
    modifier: Modifier = Modifier,
) {
    val speakerFocus = remember { FocusRequester() }
    val track = nowPlaying?.takeIf { it.title.isNotEmpty() }
    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.aboveWithoutSpace()) {
            message?.let {
                Text(
                    text = stringResource(it.text),
                    style = CasaType.body,
                    color = it.tone.color,
                    modifier = Modifier
                        .padding(bottom = CasaSpace.small)
                        .background(CasaTheme.colors.surface, CasaTheme.shapes.pill)
                        .padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(barHeight),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onOpen,
                modifier = Modifier.weight(1f).height(barHeight).testTag(MINI_PLAYER_TAG),
                shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
                colors = CasaFocus.colors(),
                border = CasaFocus.border(CasaTheme.shapes.card, resting = CasaFocus.edge(CasaTheme.shapes.card)),
                scale = CasaFocus.wideScale,
            ) {
                Row(modifier = Modifier.height(barHeight), verticalAlignment = Alignment.CenterVertically) {
                    BarContent(
                        title = when {
                            speaker == null -> stringResource(noSpeaker)
                            track == null -> stringResource(R.string.mini_nothing_playing)
                            else -> track.title
                        },
                        subtitle = track?.subtitle.orEmpty(),
                        artUrl = track?.artUrl(ArtSize.S160),
                    )
                }
            }
            SpeakerButton(
                speaker = speaker,
                playing = track?.isPlaying == true,
                onClick = { onOpenSpeakers(speakerFocus) },
                modifier = Modifier.focusRequester(speakerFocus),
            )
            if (track != null) PlayPauseButton(playing = track.isPlaying, onClick = onPlayPause)
        }
    }
}

/* The message sits on the content above the bar instead of taking a line from it, so it does not resize the content. */
private fun Modifier.aboveWithoutSpace() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, 0) { placeable.place(0, -placeable.height) }
}

@Composable
private fun RowScope.BarContent(title: String, subtitle: String, artUrl: String?) {
    Artwork(url = artUrl, modifier = Modifier.padding(start = (barHeight - artSize) / 2).size(artSize), shape = CasaTheme.shapes.card)
    Column(modifier = Modifier.weight(1f).padding(horizontal = CasaSpace.medium)) {
        Text(text = title, style = CasaType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpeakerButton(speaker: Player?, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(barHeight),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.card, resting = CasaFocus.edge(CasaTheme.shapes.card)),
        scale = CasaFocus.scale,
    ) {
        Row(
            modifier = Modifier.height(barHeight).padding(horizontal = CasaSpace.large).widthIn(max = speakerMaxWidth),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (speaker == null) {
                Icon(imageVector = Icons.Rounded.Speaker, contentDescription = null, modifier = Modifier.size(speakerIconSize))
            } else {
                Box(
                    modifier = Modifier
                        .size(stateDotSize)
                        .background(if (playing) CasaTheme.colors.accent else CasaTheme.colors.textTertiary, CircleShape),
                )
            }
            Column {
                Text(
                    text = speaker?.name ?: stringResource(R.string.action_speakers),
                    style = CasaType.body,
                    color = if (speaker?.available == false) CasaTheme.colors.textTertiary else LocalContentColor.current,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (speaker?.available == false) {
                    Text(
                        text = stringResource(R.string.speaker_unavailable),
                        style = CasaType.caption,
                        color = CasaTheme.colors.textTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayPauseButton(playing: Boolean, onClick: () -> Unit) = CasaIconButton(
    icon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
    contentDescription = stringResource(if (playing) R.string.action_pause else R.string.action_play),
    onClick = onClick,
    size = barHeight,
    iconSize = playPauseIconSize,
)

internal val previewSpeaker = Player(playerId = "living", name = "Living Room")

internal val previewNowPlaying = NowPlaying(
    speakerId = previewSpeaker.playerId,
    speakerName = previewSpeaker.name,
    speakerAvailable = true,
    queueId = "living",
    shuffle = false,
    repeat = RepeatMode.OFF,
    queueItemCount = 14,
    title = "Northern Lights",
    subtitle = "The Example Band · Quiet Hours",
    baseUrl = "https://music.example.com",
    image = null,
    imageUrl = null,
    duration = 212,
    isPlaying = true,
    canSeek = true,
    hasQueue = true,
    audioFormat = null,
    trackRef = null,
)

@Composable
private fun MiniPlayerPreview(
    nowPlaying: NowPlaying?,
    speaker: Player?,
    noSpeaker: Int = R.string.mini_no_speaker_available,
    message: PlaybackMessage? = null,
) {
    CasaAmpTheme {
        Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            MiniPlayer(
                nowPlaying = nowPlaying,
                speaker = speaker,
                noSpeaker = noSpeaker,
                message = message,
                onOpen = {},
                onPlayPause = {},
                onOpenSpeakers = {},
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun MiniPlayerPlayingPreview() = MiniPlayerPreview(previewNowPlaying, previewSpeaker)

@Preview(device = "id:tv_1080p")
@Composable
private fun MiniPlayerPausedWithMessagePreview() = MiniPlayerPreview(
    previewNowPlaying.copy(isPlaying = false),
    previewSpeaker,
    message = PlaybackMessage(R.string.playback_failed, MessageTone.Error),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun MiniPlayerNothingPlayingPreview() =
    MiniPlayerPreview(previewNowPlaying.copy(title = "", subtitle = "", isPlaying = false), previewSpeaker)

@Preview(device = "id:tv_1080p")
@Composable
private fun MiniPlayerNoSpeakersPreview() =
    MiniPlayerPreview(nowPlaying = null, speaker = null, noSpeaker = R.string.mini_no_speakers)

@Preview(device = "id:tv_1080p")
@Composable
private fun MiniPlayerNoSpeakerAvailablePreview() = MiniPlayerPreview(nowPlaying = null, speaker = null)
