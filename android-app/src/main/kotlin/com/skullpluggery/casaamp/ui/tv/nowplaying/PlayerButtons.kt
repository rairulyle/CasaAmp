/*
 * Contains sizes adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files app/src/main/kotlin/com/mochyy/mochymusic/ui/player/
 * TurntableControls.kt (the pills' size and gap, the chevron's size, and from which width the pills stand beside the
 * title) and PlayerControls.kt (PlayerTransportRow: the buttons, glyphs and gaps as parts of the row's width), licensed
 * under the GNU General Public License, version 3. Changed for CasaAmp: written anew on its own buttons, with room for
 * the skips of spoken items and rules for windows that do not hold the stack.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

/* A finger gets 48 dp of each: Compose widens what is smaller, and the gaps leave it the room. */
private val pillSize = DpSize(59.dp, 42.dp)
private val pillGap = 11.dp
private val pillIconSize = 30.dp
private val chevronIconSize = 24.dp
private val smallIconSize = 20.dp
internal val PillsWidth = pillSize.width
internal val BesideGap = 14.dp
internal val MoreSize = 43.dp
internal val BesideTitleSize = 40.dp

private const val BUTTON_GAP = 0.09f
private const val BUTTON_ICON = 0.73f
private val gapLeast = 22.dp
private val gapMost = 40.dp
private val spokenGap = CasaSpace.small

internal const val MOST_PILLS = 4
internal val stackGap = CasaSpace.medium
private val pillsBesideTitleFrom = 500.dp

/* How much of its height the turntable keeps over a stack of pills. */
private const val LEAST_ART = 0.9f

/* Words beside pills have room for at least this much of a name, or the buttons go in a row and leave them the width. */
private const val NAME_EMS = 8f

/* Light over any artwork, whose colors can clash with the palette's own fill. */
private const val BUTTON_FILL = 0.12f
private val speakerIconSize = 18.dp

/* Where a window has play and its neighbors: large in a row under the bar, or in a stack of pills above the title or
   beside it, always clear of the turntable's plinth. */
internal enum class PrimaryPlace { Row, Stack, StackBeside }

internal fun primaryPlace(look: NowPlayingLook, actions: List<PlayerAction>, layout: WindowLayout): PrimaryPlace = when (look) {
    NowPlayingLook.COVER -> PrimaryPlace.Row
    NowPlayingLook.VINYL -> when {
        PlayerAction.SKIP_BACK in actions -> PrimaryPlace.Row
        layout.vinylOverPills != null -> PrimaryPlace.Stack
        layout.roomAboveBar >= tallestStack && layout.besidePillsWidth >= layout.emsOf(CasaType.rowTitle, NAME_EMS) -> PrimaryPlace.StackBeside
        else -> PrimaryPlace.Row
    }
}

/* The height of a turntable over a stack of pills above the title, whatever plays, so it keeps its size from item to item. Null
   where the window has no such stack, as it would be wide enough to have it beside the title, or the turntable would be too
   small for it. The pills keep their place when the lyrics' card comes or goes. */
internal val WindowLayout.vinylOverPills: Dp?
    get() {
        val tight = if (holdsLyricsCard) withoutLyricsCard.withLyricsCard() else this
        return minOf(overPills, vinylWanted).takeIf { artAbove && artShown && laptop == null && width < pillsBesideTitleFrom && tight.overPills >= tight.vinylWanted * LEAST_ART }
    }

private val WindowLayout.overPills get() = edges.top + roomAboveTitle - stackGap * 2 - stackHeight(MOST_PILLS)

/* What the arrow for the rest and the pills leave to the words between them. */
internal val WindowLayout.besidePillsWidth: Dp get() = columnWidth - MoreSize - PillsWidth - BesideGap * 2

internal fun stackHeight(count: Int): Dp = pillSize.height * count + pillGap * (count - 1)

/* With the gap to the bar under it. */
internal val tallestStack = stackHeight(MOST_PILLS) + CasaSpace.small

internal class RowSizes(val button: Dp, val gap: Dp)

/* Three buttons have Mochy's sizes; five share the width. */
internal fun rowSizes(width: Dp, count: Int, button: Dp): RowSizes =
    if (count <= 3) {
        RowSizes(button, (width * BUTTON_GAP).coerceIn(gapLeast, gapMost))
    } else {
        RowSizes(minOf(button, (width - spokenGap * (count - 1)) / count).coerceAtLeast(TouchTarget), spokenGap)
    }

internal class PlayerButtonState(
    val track: NowPlaying,
    val like: PlayingLike?,
    val actions: NowPlayingActions,
    val playPauseFocus: FocusRequester,
    val likeFocus: FocusRequester = FocusRequester(),
)

@Composable
internal fun PlayerButtonState.Pills(modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(pillGap)) {
        LikeButton(pillSize)
        track.transportActions.forEach { key(it) { ActionButton(it, pillSize, pillIconSize) } }
    }
}

@Composable
internal fun PlayerButtonState.TransportRow(modifier: Modifier = Modifier, most: Dp = LocalWindowLayout.current.transportButton) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val shown = track.transportActions
        val sizes = rowSizes(maxWidth, shown.size, most)
        Row(horizontalArrangement = Arrangement.spacedBy(sizes.gap)) {
            /* A button keeps the focus as its own where the next item brings others beside it. */
            shown.forEach { key(it) { ActionButton(it, DpSize(sizes.button, sizes.button), sizes.button * BUTTON_ICON, container = Color.Transparent) } }
        }
    }
}

/* In a look whose transport stands in a row: the like and what opens the rest, beside the title. */
@Composable
internal fun PlayerButtonState.LikeAndMore(menu: MoreMenu, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        LikeButton(DpSize(BesideTitleSize, BesideTitleSize))
        MoreButton(menu, BesideTitleSize)
    }
}

@Composable
private fun PlayerButtonState.LikeButton(size: DpSize) {
    if (like == null) return
    val face = faceOf(like)
    TouchButton(face.icon, face.label, { actions.toggleLike(like) }, size, smallIconSize, Modifier.focusRequester(likeFocus), tint = CasaTheme.colors.accent.takeIf { face.active == true })
}

@Composable
private fun PlayerButtonState.ActionButton(action: PlayerAction, size: DpSize, iconSize: Dp, container: Color = buttonFill()) {
    val (icon, label) = when (action) {
        PlayerAction.PREVIOUS -> Icons.Rounded.FastRewind to R.string.action_previous
        PlayerAction.SKIP_BACK -> Icons.Rounded.Replay30 to R.string.action_skip_back
        PlayerAction.PLAY_PAUSE -> playPauseFace(track.isPlaying, track.showsStarting)
        PlayerAction.SKIP_FORWARD -> Icons.Rounded.Forward30 to R.string.action_skip_forward
        PlayerAction.NEXT -> Icons.Rounded.FastForward to R.string.action_next
    }
    TouchButton(
        icon = icon,
        label = stringResource(label),
        onClick = { actions.act(action, track) },
        size = size,
        iconSize = iconSize,
        container = container,
        modifier = if (action == PlayerAction.PLAY_PAUSE) Modifier.focusRequester(playPauseFocus) else Modifier,
    )
}

/* The open menu draws its own in this one's place. */
@Composable
internal fun MoreButton(menu: MoreMenu, size: Dp, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val layout = LocalWindowLayout.current
    TouchButton(
        icon = Icons.Rounded.ExpandLess,
        label = stringResource(R.string.action_more),
        onClick = menu::show,
        size = DpSize(size, size),
        iconSize = chevronIconSize,
        modifier = modifier
            .onGloballyPositioned { menu.stands(with(density) { DpRect(it.positionInRoot().let { at -> DpOffset(at.x.toDp(), at.y.toDp()) }, it.size.toSize().toDpSize()) }, layout) }
            .alpha(if (menu.open) 0f else 1f)
            .focusRequester(menu.focus),
    )
}

@Composable
internal fun SpeakerLine(name: String, available: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: Boolean = true) = CasaSurface(
    onClick = onClick,
    modifier = modifier.okOrLooks(onClick),
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = CasaFocus.colors(container = Color.Transparent, content = if (available) CasaTheme.colors.textSecondary else CasaTheme.colors.textTertiary),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = CasaFocus.scale,
) {
    Row(
        modifier = Modifier.height(TouchTarget).padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph) Icon(imageVector = Icons.Rounded.Speaker, contentDescription = stringResource(R.string.action_speakers), modifier = Modifier.size(speakerIconSize))
        Text(text = name, style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun buttonFill(): Color = CasaTheme.colors.text.copy(alpha = BUTTON_FILL)

@Composable
internal fun TouchButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    size: DpSize,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    container: Color = buttonFill(),
    tint: Color? = null,
    iconModifier: Modifier = Modifier,
    interactions: MutableInteractionSource = remember { MutableInteractionSource() },
) = CasaSurface(
    onClick = onClick,
    interactions = interactions,
    modifier = modifier.okOrLooks(onClick).size(size),
    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
    colors = CasaFocus.colors(container = container),
    border = CasaFocus.border(CasaTheme.shapes.pill),
    scale = CasaFocus.scale,
) {
    Icon(imageVector = icon, contentDescription = label, tint = tint ?: LocalContentColor.current, modifier = iconModifier.givesWay(interactions).size(iconSize).align(Alignment.Center))
}
