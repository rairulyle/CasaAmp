package com.skullpluggery.casaamp.ui.tv.frame

import com.skullpluggery.casaamp.ui.common.playPauseFace
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.session.ConnectionNotice
import com.skullpluggery.casaamp.core.session.speakerAwaited
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadgeHeight
import com.skullpluggery.casaamp.theme.QualityIcon
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MarqueeText
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.rememberMarqueeGroup
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.tierLabel

/* What the emulator frame route (scripts/tv-frames.sh) looks for before it presses OK. */
const val MINI_PLAYER_TAG = "mini-player"
val BarItemHeight = 56.dp
private val barItemMostHeight = 72.dp
private val lineMargin = CasaSpace.small / 2
internal val MiniPlayerWidth = 228.dp
internal val MiniPlayerMostWidth = 360.dp
private val artSize = 40.dp

/* The line keeps clear of the rounded corners. It lies on the lower edge, where large text just leaves it room, and with a
   remote inside the focus ring, which would cover it there. */
private val lineEnds = CasaSpace.medium
private val lineRise = CasaSpace.hairline
private val lineRiseInRing = CasaSpace.focusRingWidth
private val stateIconSize = 24.dp
private val speakerIconSize = 22.dp
private val stateDotSize = 8.dp
internal val speakerTextMaxWidth = 140.dp

internal val MessageTone.color: Color
    @Composable get() = when (this) {
        MessageTone.Error -> CasaTheme.colors.error
        MessageTone.Info -> CasaTheme.colors.textSecondary
    }

internal data class MiniPlayerFit(val height: Dp, val details: Boolean)

/* With a large font the compact player grows until it holds both its lines, and where that would be too much of a small
   window, the second one goes. Neither is ever cut. */
internal fun miniPlayerFit(layout: WindowLayout): MiniPlayerFit {
    val title = layout.lineOf(CasaType.body) + lineMargin * 2
    val both = title + maxOf(layout.lineOf(CasaType.caption), QualityBadgeHeight)
    return when {
        layout.television -> MiniPlayerFit(BarItemHeight, details = true)
        both <= barItemMostHeight -> MiniPlayerFit(maxOf(both, BarItemHeight), details = true)
        else -> MiniPlayerFit(maxOf(title, BarItemHeight), details = false)
    }
}

/* The bar's compact player: what plays and whether it plays. Names too long for it scroll once for each track and
   again when it takes focus, then rest. OK opens now playing; the glyph only shows the state. On a browse screen the
   remote's play/pause key pauses and resumes, as everywhere in the app; by touch the glyph does. */
@Composable
fun MiniPlayer(track: NowPlaying, position: () -> Double, tier: QualityTier?, silentHere: Boolean, onOpen: () -> Unit, onPlayPause: () -> Unit, modifier: Modifier = Modifier) {
    val touch = showsPointerControls()
    val fit = miniPlayerFit(LocalWindowLayout.current)
    var timesFocused by remember { mutableIntStateOf(0) }
    CasaSurface(
        onClick = onOpen,
        modifier = modifier.onFocusChanged { if (it.isFocused) timesFocused++ }.height(fit.height).testTag(MINI_PLAYER_TAG),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.overArt(),
        border = CasaFocus.border(CasaTheme.shapes.card, resting = CasaFocus.edge(CasaTheme.shapes.card)),
        scale = CasaFocus.scale,
    ) {
        val marquee = rememberMarqueeGroup(round = Triple(track.title, track.subtitle, timesFocused))
        Row(
            modifier = Modifier.height(fit.height).padding(horizontal = (BarItemHeight - artSize) / 2),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(url = track.artUrl(ArtSize.S160), modifier = Modifier.size(artSize), shape = CasaTheme.shapes.thumb)
            Column(modifier = Modifier.weight(1f)) {
                MarqueeText(text = track.title, style = CasaType.body, group = marquee)
                if (fit.details) Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                    tier?.let { QualityIcon(tier = it, label = stringResource(tierLabel(it))) }
                    val line = if (silentHere) stringResource(R.string.speaker_silent_here) else track.subtitle
                    if (line.isNotEmpty()) {
                        MarqueeText(text = line, style = CasaType.caption, group = marquee, color = CasaTheme.colors.textSecondary)
                    }
                }
            }
            val (icon, action) = playPauseFace(track.isPlaying, track.showsStarting)
            if (touch) {
                Box(modifier = Modifier.size(TouchTarget).clickable(role = Role.Button, onClick = onPlayPause), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(action),
                        modifier = Modifier.size(stateIconSize),
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(if (track.showsStarting) action else if (track.isPlaying) R.string.speaker_playing else R.string.speaker_paused),
                    modifier = Modifier.size(stateIconSize),
                )
            }
        }
        PlayedLine(track, position, Modifier.align(Alignment.BottomCenter).padding(start = lineEnds, end = lineEnds, bottom = if (touch) lineRise else lineRiseInRing))
    }
}

/* Has the cover ready for a compact player that is not there yet, so that it does not come up with an empty one. */
@Composable
internal fun MiniPlayerArtEffect(track: NowPlaying) {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { artSize.roundToPx() }
    val url = track.artUrl(ArtSize.S160)
    LaunchedEffect(url, size) {
        url?.let { SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(it).size(size).build()) }
    }
}

/* The compact player's place with nothing queued; there is nothing to open. */
@Composable
fun NothingPlayingChip(modifier: Modifier = Modifier) {
    val shape = CasaTheme.shapes.card
    Row(
        modifier = modifier
            .height(BarItemHeight)
            .background(CasaTheme.colors.overArt, shape)
            .padding(horizontal = (BarItemHeight - artSize) / 2),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = null, modifier = Modifier.size(artSize), shape = CasaTheme.shapes.thumb)
        Text(text = stringResource(R.string.mini_nothing_playing), style = CasaType.body, color = CasaTheme.colors.textSecondary, maxLines = 1)
    }
}

internal sealed interface SpeakerFace {
    data object Awaited : SpeakerFace
    data class Chosen(val speaker: Player) : SpeakerFace
    data class Missing(@StringRes val reason: Int) : SpeakerFace
}

internal fun speakerFace(notice: ConnectionNotice?, speaker: Player?, @StringRes noSpeaker: Int?): SpeakerFace = when {
    speakerAwaited(notice, chosen = speaker != null, settled = noSpeaker != null) -> SpeakerFace.Awaited
    speaker != null -> SpeakerFace.Chosen(speaker)
    else -> SpeakerFace.Missing(noSpeaker ?: R.string.bar_no_speaker)
}

/* Opens the speakers panel. With a speaker chosen it is a round button with that speaker's state; with none,
   it says why, since nothing can play until one is chosen. While that is awaited it keeps its place and focus and
   does nothing. */
@Composable
internal fun SpeakerButton(face: SpeakerFace, playing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = CasaTheme.shapes.pill
    val awaited = face == SpeakerFace.Awaited
    val name = when (face) {
        SpeakerFace.Awaited -> stringResource(R.string.speaker_awaited)
        is SpeakerFace.Chosen -> face.speaker.name
        is SpeakerFace.Missing -> stringResource(face.reason)
    }
    CasaSurface(
        onClick = { if (!awaited) onClick() },
        pressable = !awaited,
        modifier = modifier.height(BarItemHeight).semantics {
            contentDescription = name
            if (awaited) disabled()
        },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = CasaFocus.overArt(),
        border = CasaFocus.border(shape),
        scale = CasaFocus.scale,
    ) {
        /* The bar has room for a short label only, without the speaker glyph: why no speaker can play is in the button's
           description, the Speakers panel and now playing. */
        when (face) {
            SpeakerFace.Awaited -> Box(modifier = Modifier.size(BarItemHeight), contentAlignment = Alignment.Center) { LoadingRing() }
            is SpeakerFace.Missing -> Box(modifier = Modifier.height(BarItemHeight).padding(horizontal = CasaSpace.medium), contentAlignment = Alignment.Center) {
                Text(text = stringResource(R.string.bar_no_speaker), style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = speakerTextMaxWidth))
            }
            is SpeakerFace.Chosen -> Box(modifier = Modifier.size(BarItemHeight), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Speaker,
                    contentDescription = null,
                    tint = if (face.speaker.available) CasaTheme.colors.text else CasaTheme.colors.textTertiary,
                    modifier = Modifier.size(speakerIconSize),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(CasaSpace.control)
                        .size(stateDotSize)
                        .background(if (playing) CasaTheme.colors.accent else CasaTheme.colors.textTertiary, CircleShape),
                )
            }
        }
    }
}

/* A short message about the last thing asked of the speaker; it goes by itself. */
@Composable
fun MessageChip(message: PlaybackMessage?, modifier: Modifier = Modifier) {
    Box(modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        message?.let {
            Text(
                text = textOf(it),
                style = CasaType.body,
                color = it.tone.color,
                modifier = Modifier
                    .background(CasaTheme.colors.surface, CasaTheme.shapes.pill)
                    .padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            )
        }
    }
}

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
    artist = "The Example Band",
    album = "Quiet Hours",
    baseUrl = "https://music.example.com",
    image = null,
    imageUrl = null,
    duration = 212,
    isPlaying = true,
    canSeek = true,
    hasQueue = true,
    trackRef = null,
    artistPage = null,
    albumPage = null,
)

@Composable
private fun PlayerPreview(content: @Composable () -> Unit) {
    CasaAmpTheme {
        Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
    }
}

@Preview
@Composable
private fun MiniPlayerPlayingPreview() = PlayerPreview { MiniPlayer(previewNowPlaying, position = { 55.0 }, tier = QualityTier.HI_RES, silentHere = false, onOpen = {}, onPlayPause = {}, modifier = Modifier.width(MiniPlayerWidth)) }

@Preview
@Composable
private fun MiniPlayerPausedPreview() = PlayerPreview { MiniPlayer(previewNowPlaying.copy(isPlaying = false), position = { 55.0 }, tier = null, silentHere = false, onOpen = {}, onPlayPause = {}, modifier = Modifier.width(MiniPlayerWidth)) }

@Preview
@Composable
private fun SpeakerButtonPreview() = PlayerPreview {
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        SpeakerButton(SpeakerFace.Chosen(previewSpeaker), playing = true, onClick = {})
        SpeakerButton(SpeakerFace.Missing(R.string.mini_no_speakers), playing = false, onClick = {})
        SpeakerButton(SpeakerFace.Awaited, playing = false, onClick = {})
    }
}

@Preview
@Composable
private fun MessageChipPreview() = PlayerPreview { MessageChip(PlaybackMessage(R.string.playback_failed, MessageTone.Error)) }
