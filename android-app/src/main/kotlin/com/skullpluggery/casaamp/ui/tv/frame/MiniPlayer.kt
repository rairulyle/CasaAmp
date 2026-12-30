package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import com.skullpluggery.casaamp.theme.ArtworkColors
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.QualityBadgeHeight
import com.skullpluggery.casaamp.theme.QualityIcon
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LoadingRing
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MarqueeText
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.rememberMarqueeGroup
import com.skullpluggery.casaamp.ui.common.showsPointerControls
import com.skullpluggery.casaamp.ui.common.textOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.tierLabel
import com.skullpluggery.casaamp.ui.tv.nav.Destination

/* What the emulator frame route (scripts/tv-frames.sh) looks for before it presses OK. */
const val MINI_PLAYER_TAG = "mini-player"
val BarItemHeight = 56.dp
private val barItemMostHeight = 72.dp
private val lineMargin = CasaSpace.small / 2
internal val MiniPlayerWidth = 240.dp
internal val MiniPlayerMostWidth = 340.dp
private val playerStops = setOf(BarItem.Player, BarItem.PlayPause, BarItem.Next)
private val artSize = 44.dp
private val artInset = (BarItemHeight - artSize) / 2

/* The cover's corner runs parallel to the player's. */
internal val compactCorner = 22.dp
internal val coverCorner = compactCorner - artInset
private val playerShape = RoundedCornerShape(compactCorner)
private val artShape = RoundedCornerShape(coverCorner)

/* A finger needs more of a button than a focus ring does, and a TV's player has less room. */
private val WindowLayout.playerButton: Dp get() = if (television) 40.dp else TouchTarget

/* The line keeps clear of the rounded corners. It lies on the lower edge, where large text just leaves it room, and with a
   remote inside the focus ring, which would cover it there. */
private val lineEnds = compactCorner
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
        both <= barItemMostHeight -> MiniPlayerFit(maxOf(both, BarItemHeight), details = true)
        else -> MiniPlayerFit(maxOf(title, BarItemHeight), details = false)
    }
}

/* The compact player, in the music's own colors, over the destinations or beside them in one bar: what plays, where it is,
   play or pause, and the next song. Names too long for it scroll once for each track and again when it takes focus, then rest.
   It opens now playing. With a remote its two buttons are stops of their own (see `barMove`), and the next song shows only
   while one of the three has focus. A finger pulls the cover and the words along: far enough to a side it goes to the next or
   the previous song, and up it opens now playing. Its height never follows what plays. */
@Composable
internal fun MiniPlayer(facts: BarFacts, track: NowPlaying, frame: FrameState, wiring: (BarItem) -> Modifier, modifier: Modifier = Modifier) {
    val onPress = facts.onPress
    val layout = LocalWindowLayout.current
    val pointer = showsPointerControls()
    val fit = miniPlayerFit(layout)
    val songs = rememberSongPull(track, onNext = { onPress(BarItem.Next) }, onPrevious = facts.onPrevious)
    var timesFocused by remember { mutableIntStateOf(0) }
    val sheet = frame.playerSheet
    val showsNext = track.canSkip && (pointer || frame.focusedBarItem in playerStops)
    val buttons by animateDpAsState(layout.playerButton * if (showsNext) 2 else 1, if (LocalEffects.current.motion) CasaMotion.barJoins() else snap(), label = "playerButtons")
    var cover by remember { mutableStateOf(Rect.Zero) }
    ArtworkColors(track.artUrl(ArtSize.S80)) {
        Box(modifier = modifier.height(fit.height).growsIntoPlayer(sheet, track, CasaTheme.colors.overArtCurrent, cover).pulledBy(songs).pulledOut(sheet, enter = { onPress(BarItem.Player) })) {
            CasaSurface(
                onClick = { onPress(BarItem.Player) },
                modifier = wiring(BarItem.Player).onFocusChanged { if (it.isFocused) timesFocused++ }.matchParentSize().testTag(MINI_PLAYER_TAG),
                shape = ClickableSurfaceDefaults.shape(playerShape),
                colors = CasaFocus.overArt(CasaTheme.colors.overArtCurrent),
                border = CasaFocus.border(playerShape, resting = CasaFocus.edge(playerShape)),
                /* It would grow away from the buttons that lie on it. */
                scale = CasaFocus.still,
            ) {
                val marquee = rememberMarqueeGroup(round = Triple(track.title, track.subtitle, timesFocused))
                Row(
                    modifier = Modifier
                        .height(fit.height)
                        .padding(start = artInset, end = artInset + buttons)
                        .clipToBounds()
                        .graphicsLayer {
                            translationX = songs.shift
                            alpha = songs.alpha
                        },
                    horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(url = track.artUrl(ArtSize.S160), modifier = Modifier.size(artSize).onGloballyPositioned { cover = it.boundsInRoot() }, shape = artShape)
                    Column(modifier = Modifier.weight(1f)) {
                        MarqueeText(text = track.title, style = CasaType.body, group = marquee)
                        if (fit.details) Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                            facts.tier?.let { QualityIcon(tier = it, label = stringResource(tierLabel(it))) }
                            val line = if (facts.silentHere) stringResource(R.string.speaker_silent_here) else track.subtitle
                            if (line.isNotEmpty()) {
                                MarqueeText(text = line, style = CasaType.caption, group = marquee, color = CasaTheme.colors.textSecondary)
                            }
                        }
                    }
                }
                PlayedLine(track, facts.position, Modifier.align(Alignment.BottomCenter).padding(start = lineEnds, end = lineEnds, bottom = if (pointer) lineRise else lineRiseInRing))
            }
            /* A surface with focus comes before what lies on it. */
            Row(modifier = Modifier.zIndex(1f).align(Alignment.CenterEnd).padding(end = artInset).width(buttons)) {
                val (icon, action) = playPauseFace(track.isPlaying, track.showsStarting)
                PlayerButton(icon, stringResource(action), onClick = { onPress(BarItem.PlayPause) }, wiring(BarItem.PlayPause))
                if (showsNext) PlayerButton(Icons.Rounded.SkipNext, stringResource(R.string.action_next), onClick = { onPress(BarItem.Next) }, wiring(BarItem.Next))
            }
        }
    }
}

/* Without a backing: it stands on the player. Under a finger its icon goes in and springs back. */
@Composable
private fun PlayerButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) CasaMotion.PRESSED_SCALE else 1f, if (LocalEffects.current.motion) CasaMotion.press() else snap(), label = "playerButton")
    CasaSurface(
        onClick = onClick,
        interactions = interactions,
        modifier = modifier.size(LocalWindowLayout.current.playerButton),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CircleShape),
        scale = CasaFocus.still,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.align(Alignment.Center).size(stateIconSize).graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        )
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

private fun previewFacts(tier: QualityTier?) =
    BarFacts(Destination.Home, previewNowPlaying, position = { 55.0 }, playerShown = true, tier = tier, silentHere = false, offersStats = true, onPress = {}, onPrevious = {})

@Composable
private fun PlayerPreview(content: @Composable () -> Unit) {
    CasaAmpTheme {
        Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
    }
}

@Preview
@Composable
private fun MiniPlayerPlayingPreview() = PlayerPreview { MiniPlayer(previewFacts(tier = QualityTier.HI_RES), previewNowPlaying, FrameState(), wiring = { Modifier }, modifier = Modifier.width(MiniPlayerWidth)) }

@Preview
@Composable
private fun MiniPlayerPausedPreview() = PlayerPreview { MiniPlayer(previewFacts(tier = null), previewNowPlaying.copy(isPlaying = false), FrameState(), wiring = { Modifier }, modifier = Modifier.width(MiniPlayerWidth)) }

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
