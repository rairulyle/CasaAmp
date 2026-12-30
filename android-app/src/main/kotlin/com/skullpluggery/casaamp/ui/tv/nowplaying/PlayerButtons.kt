/*
 * Contains sizes adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files app/src/main/kotlin/com/mochyy/mochymusic/ui/player/
 * TurntableControls.kt (the pills' size and gap, the chevron's size, and from which width the pills stand beside the
 * title) and PlayerControls.kt (PlayerTransportRow: the buttons, glyphs and gaps as parts of the row's width), licensed
 * under the GNU General Public License, version 3. Changed for CasaAmp, 2026: written anew on its own buttons, with room for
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.playback.transportActions
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

/* A finger gets 48 dp of each: Compose widens what is smaller, and the gaps leave it the room. */
internal val pillSize = DpSize(59.dp, 40.dp)
private val pillGap = 8.dp
internal val pillRowGap = CasaSpace.small
private val pillIconSize = 30.dp
private val chevronIconSize = 24.dp
private val smallIconSize = 20.dp
internal val PillsWidth = pillSize.width
internal val BesideGap = 14.dp
internal val MoreSize = 43.dp
private val besideTransportSize = 40.dp

private const val BUTTON_GAP = 0.09f
private const val BUTTON_ICON = 0.73f
private val gapLeast = CasaSpace.control
private val endGap = CasaSpace.small
private val gapMost = 40.dp
private val spokenGap = CasaSpace.small / 2

internal const val MOST_PILLS = 5
internal val stackGap = CasaSpace.medium
internal val pillsBesideTitleFrom = 500.dp

/* Words beside pills have room for at least this much of a name, or the buttons go in a row and leave them the width. */
private const val NAME_EMS = 8f

/* Light over any artwork, whose colors can clash with the palette's own fill. */
private const val BUTTON_FILL = 0.12f
private val speakerIconSize = 18.dp

/* Where a window has play and its neighbors: large in a row under the bar, or as pills, always clear of the turntable's arm: in
   a stack above the title or beside it, or in a row over the turntable's lower part. */
internal enum class PrimaryPlace { Row, Stack, StackBeside, PillRow }

internal fun primaryPlace(look: NowPlayingLook, actions: List<PlayerAction>, layout: WindowLayout): PrimaryPlace = when (look) {
    NowPlayingLook.COVER -> PrimaryPlace.Row
    NowPlayingLook.VINYL -> when {
        layout.vinylAbove -> if (PlayerAction.SKIP_BACK in actions) PrimaryPlace.PillRow else layout.vinylColumn.place
        PlayerAction.SKIP_BACK in actions -> PrimaryPlace.Row
        layout.roomAboveBar >= tallestStack && layout.wordsFitBesidePills -> PrimaryPlace.StackBeside
        else -> PrimaryPlace.Row
    }
}

internal val WindowLayout.wordsFitBesidePills: Boolean get() = besidePillsWidth >= emsOf(CasaType.rowTitle, NAME_EMS)

/* What the pills leave to the words beside them. */
internal val WindowLayout.besidePillsWidth: Dp get() = columnWidth - PillsWidth - BesideGap

internal fun stackHeight(count: Int): Dp = pillSize.height * count + pillGap * (count - 1)

/* With the gap to the bar under it. */
internal val tallestStack = stackHeight(MOST_PILLS) + CasaSpace.small

internal class RowSizes(val button: Dp, val gap: Dp)

/* `count` buttons between the like and what opens the rest, which stand at the row's ends, `ends` of them. Up to three have
   their full sizes where the width allows, in the middle of the row whatever stands at its ends; five share what there is. */
internal fun rowSizes(width: Dp, count: Int, ends: Int, button: Dp): RowSizes {
    if (count > 3) return RowSizes(minOf(button, (width - besideTransportSize * ends - spokenGap * (count + ends - 1)) / count), spokenGap)
    val middle = if (ends == 0) width else width - (besideTransportSize + endGap) * 2
    val size = minOf(button, (middle - gapLeast * 2) / 3)
    return RowSizes(size, ((middle - size * 3) / 2).coerceAtMost((width * BUTTON_GAP).coerceAtMost(gapMost)))
}

/* Seven buttons reach a little into the margins of a narrow window, rather than being too small for a finger. */
internal fun rowWidth(width: Dp, count: Int, ends: Int): Dp =
    maxOf(width, minOf(width + CasaSpace.control * 2, TouchTarget * (count + ends)))

internal class PlayerButtonState(
    val track: NowPlaying,
    val like: PlayingLike?,
    val actions: NowPlayingActions,
    val playPauseFocus: FocusRequester,
    val likeFocus: FocusRequester = FocusRequester(),
)

@Composable
internal fun PlayerButtonState.Pills(menu: MoreMenu, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(pillGap)) {
        MoreButton(menu, pillSize)
        LikeButton(pillSize)
        track.transportActions.forEach { key(it) { ActionButton(it, pillSize, pillIconSize) } }
    }
}

/* Across the column of a phone, in the middle of a wide one. */
@Composable
internal fun PlayerButtonState.PillRow(menu: MoreMenu, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val shown = track.transportActions
        val ends = listOfNotNull(like, menu).size
        val width = rowWidth(maxWidth, shown.size, ends)
        val size = pillInRow(width, shown.size + ends)
        Row(modifier = Modifier.requiredWidth(width), horizontalArrangement = if (LocalWindowLayout.current.compact) Arrangement.SpaceBetween else Arrangement.spacedBy(pillGap, Alignment.CenterHorizontally)) {
            MoreButton(menu, size)
            LikeButton(size)
            shown.forEach { key(it) { ActionButton(it, size, pillIconSize) } }
        }
    }
}

internal fun pillInRow(width: Dp, count: Int): DpSize {
    val gap = if (count > MOST_PILLS) spokenGap else pillGap
    return pillSize.copy(width = minOf(pillSize.width, (width - gap * (count - 1)) / count))
}

@Composable
internal fun PlayerButtonState.TransportRow(modifier: Modifier = Modifier, menu: MoreMenu? = null, most: Dp = LocalWindowLayout.current.transportButton) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val shown = track.transportActions
        val ends = listOfNotNull(like, menu).size
        val width = rowWidth(maxWidth, shown.size, ends)
        val sizes = rowSizes(width, shown.size, ends, most)
        val end = DpSize(besideTransportSize, besideTransportSize)
        Row(modifier = Modifier.requiredWidth(width), horizontalArrangement = if (ends == 0) Arrangement.Center else Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (like != null) LikeButton(end) else if (ends > 0 && shown.size <= 3) Spacer(modifier = Modifier.size(end))
            Row(horizontalArrangement = Arrangement.spacedBy(sizes.gap)) {
                /* A button keeps the focus as its own where the next item brings others beside it. */
                shown.forEach { key(it) { ActionButton(it, DpSize(sizes.button, sizes.button), sizes.button * BUTTON_ICON, container = Color.Transparent) } }
            }
            menu?.let { MoreButton(it, end) }
        }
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
        PlayerAction.PREVIOUS -> AppIcons.Previous to R.string.action_previous
        PlayerAction.SKIP_BACK -> AppIcons.SkipBack to R.string.action_skip_back
        PlayerAction.PLAY_PAUSE -> playPauseFace(track.isPlaying, track.showsStarting)
        PlayerAction.SKIP_FORWARD -> AppIcons.SkipForward to R.string.action_skip_forward
        PlayerAction.NEXT -> AppIcons.Next to R.string.action_next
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
internal fun MoreButton(menu: MoreMenu, size: DpSize, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val layout = LocalWindowLayout.current
    TouchButton(
        icon = AppIcons.Collapse,
        label = stringResource(R.string.action_more),
        onClick = menu::show,
        size = size,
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
        if (glyph) CasaIcon(icon = AppIcons.Speaker, contentDescription = stringResource(R.string.action_speakers), modifier = Modifier.size(speakerIconSize))
        Text(text = name, style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun buttonFill(): Color = CasaTheme.colors.text.copy(alpha = BUTTON_FILL)

@Composable
internal fun TouchButton(
    icon: AppIcon,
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
    CasaIcon(icon = icon, contentDescription = label, tint = tint ?: LocalContentColor.current, modifier = iconModifier.givesWay(interactions).size(iconSize).align(Alignment.Center))
}
