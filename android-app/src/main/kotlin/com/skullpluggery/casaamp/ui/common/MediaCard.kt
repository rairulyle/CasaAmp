package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.library.cardLineOf
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.providers.ProviderSource
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import kotlin.math.floor

/* Five whole cards fit beside each other, and part of a sixth, which says that the shelf goes on. */
val MediaCardWidth = 144.dp
private val playGlyphSize = 36.dp
private val playIconSize = 22.dp
private val titleChevronSize = 24.dp
private val skeletonTitleWidth = 220.dp
private const val SKELETON_CARDS = 7

private val MediaItem.playsOnClick get() = mediaType == MediaType.TRACK || mediaType == MediaType.RADIO || mediaType == MediaType.PODCAST_EPISODE

@Composable
private fun shapeOf(item: MediaItem): Shape = if (item.mediaType == MediaType.ARTIST) CircleShape else CasaTheme.shapes.card

@Composable
private fun secondLineOf(item: MediaItem): String = cardLineOf(creditedOf(item), kind = cardKindOf(item)?.let { stringResource(it) }.orEmpty())

// The caller sets the width: shelves use MediaCardWidth, a grid fills its cell.
@Composable
fun MediaCard(
    item: MediaItem,
    artUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondLine: String? = null,
    source: ProviderSource? = null,
    lastAction: RowAction? = null,
) {
    val shape = shapeOf(item)
    val centred = item.mediaType == MediaType.ARTIST
    val playing = item.playsOnClick && isPlayingItem(item)
    val focused = remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    val cardActions = LocalCardActions.current
    val cover = rememberCardCover(item, artUrl)
    val open = {
        if (!item.playsOnClick) cover.opens()
        onClick()
    }
    val picture: @Composable (Modifier, (() -> Unit)?) -> Unit = { presses, onHold ->
        CasaSurface(
            onClick = open,
            onHold = onHold,
            interactions = interactions,
            modifier = presses
                .fillMaxWidth()
                .aspectRatio(1f)
                .onFocusChanged { focused.value = it.isFocused }
                .reportsFocus(item),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = CasaFocus.colors(container = Color.Transparent),
            border = CasaFocus.border(shape, aroundPicture = true),
            scale = CasaFocus.pictureScale(),
        ) {
            Artwork(url = artUrl, missing = item.placeholder, modifier = cover.modifier.fillMaxSize(), shape = shape)
            if (item.playsOnClick) PlayGlyph(playing, modifier = Modifier.align(Alignment.BottomEnd).padding(CasaSpace.small))
        }
    }
    val openMenu = remember { mutableStateOf<(() -> Unit)?>(null) }
    /* The words under the picture answer a finger as the picture does. */
    Column(modifier = modifier.tappable(interactions, enabled = true, onTap = open, onHold = cardActions?.let { { openMenu.value?.invoke() } })) {
        if (cardActions == null) {
            picture(Modifier, null)
        } else {
            MenuAnchor(menu = { close -> ItemMenu(item, cardActions, offersDislike = true, lastAction, close) }, staysVisible = true) { menu ->
                SideEffect { openMenu.value = menu }
                picture(Modifier.clickOrHold(onClick = open, onHold = menu), menu)
            }
        }
        Spacer(modifier = Modifier.height(CasaSpace.control))
        CardName(item.name, if (playing) CasaTheme.colors.accent else CasaTheme.colors.text, centred, item.isExplicit, focused)
        CardDetails(secondLine?.ifEmpty { null } ?: secondLineOf(item), source, badgeOf(item), centred)
    }
}

/* Reads the focus itself, so moving along a shelf recomposes only names. */
@Composable
private fun CardName(name: String, color: Color, centred: Boolean, explicit: Boolean, focused: State<Boolean>) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
        MarqueeText(
            text = name,
            style = CasaType.body,
            group = rememberMarqueeGroup(round = name.takeIf { focused.value }),
            color = color,
            textAlign = if (centred) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.weight(1f, fill = centred),
        )
        if (explicit) ExplicitMark()
    }
}

@Composable
private fun CardDetails(text: String, source: ProviderSource?, tier: QualityTier?, centred: Boolean) {
    val color = CasaTheme.colors.textSecondary
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = with(LocalDensity.current) { CasaType.caption.lineHeight.toDp() }),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small, if (centred) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text.isNotEmpty()) {
            Text(
                text = text,
                style = CasaType.caption,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        source?.let { SourceIcon(it, sourceIconSize(CasaType.caption), color) }
        BadgeAfter(text, tier, CasaType.caption)
    }
}

@Composable
private fun PlayGlyph(playing: Boolean, modifier: Modifier) {
    Box(
        modifier = modifier.size(playGlyphSize).background(CasaTheme.colors.scrim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (playing) {
            PlayingMark()
        } else {
            CasaIcon(icon = AppIcons.Play, contentDescription = null, tint = CasaTheme.colors.text, modifier = Modifier.size(playIconSize))
        }
    }
}

/* Scrolls a row or list a whole item at a time. On a shelf the first card always lines up with the
   shelf's title and the card before it is fully out of view: a sliver of it at the screen edge reads as a
   glitch. The room left after the last whole slot shows part of the next item, so the row reads as going on. */
@OptIn(ExperimentalFoundationApi::class)
internal class SlotSpec(private val room: Float, private val pitch: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        slotScrollDistance(offset, size, containerSize, room, pitch)
}

/* Slots start `room` in from the container's edge and repeat every `pitch`. An item between the first and
   the last slot that shows it whole stays where it is; any other moves to the nearer of those two, so items
   that start in slots stay in slots. */
internal fun slotScrollDistance(offset: Float, extent: Float, containerSize: Float, room: Float, pitch: Float): Float {
    val lastSlot = floor((containerSize - extent - 2 * room) / pitch).coerceAtLeast(0f)
    val slot = ((offset - room) / pitch).coerceIn(0f, lastSlot)
    return offset - (room + slot * pitch)
}

/* A shelf's title that opens something. With keys it is reached from its own cards only, so Down through the shelves
   goes from cards to cards; `takesFocusBack` lets focus return to it from what it opened. */
class ShelfLink(val open: () -> Unit, val takesFocusBack: () -> Boolean, val modifier: Modifier = Modifier)

/* What can be done with a shelf itself: a menu under its title, for a held finger or, on a title that opens something, a held
   OK. Keys pass any other title by, so with them the cards' own menus lead to it too, as `label`. */
class ShelfMenu(@StringRes val label: Int, val actions: List<RowAction>) {
    val onCards get() = actions.singleOrNull() ?: RowAction(AppIcons.Reorder, label, menu = { close -> ActionMenu(actions, close) })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaShelf(
    title: String,
    items: List<MediaItem>,
    baseUrl: String,
    onItem: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = MediaCardWidth,
    secondLine: ((MediaItem) -> String)? = null,
    source: ((MediaItem) -> ProviderSource?)? = null,
    titleAction: (@Composable () -> Unit)? = null,
    titleLink: ShelfLink? = null,
    menu: ShelfMenu? = null,
    order: String? = null,
    rowModifier: Modifier = Modifier,
) {
    val memory = rememberFocusMemory()
    val keys = remember(items) { items.map { it.uri } }
    memory.Follows(keys)
    val restoreKey = memory.savedKey { key -> items.any { it.uri == key } } ?: items.firstOrNull()?.uri
    val density = LocalDensity.current
    val pitch = with(density) { cardWidth.roundToPx() + CasaSpace.large.roundToPx() }
    val spec = remember(density, pitch) { SlotSpec(with(density) { CasaSpace.control.toPx() }, pitch.toFloat()) }
    val state = rememberLazyListState()
    StaysAtStart(keys, memory, first = { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, toStart = { state.requestScrollToItem(0) })
    QualitiesInView(items, keyOf = { items[it].uri }, visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } })
    /* A new `order` (the artist page's sort) starts again at the first card, and Down enters that card: a lazy
       row keeps the card it showed first in view wherever it moved. */
    var lastOrder by rememberSaveable { mutableStateOf(order) }
    LaunchedEffect(order) {
        if (isNewOrder(order, lastOrder)) memory.forget()
        if (startsAgain(state.firstVisibleItemIndex, order, lastOrder)) state.scrollToItem(0)
        lastOrder = order
    }
    var focusInside by remember { mutableStateOf(false) }
    /* A group of its own: Up from any card finds the title, however far right the card is. */
    val group = if (titleLink == null) Modifier else Modifier.onFocusChanged { focusInside = it.hasFocus }.focusGroup()
    Column(modifier = modifier.then(group)) {
        if (titleLink != null) {
            WithShelfMenu(menu) { onHold, offers -> LinkedShelfTitle(title, titleLink, canFocus = { focusInside || titleLink.takesFocusBack() }, onHold, offers) }
        } else if (menu != null) {
            WithShelfMenu(menu) { onHold, offers -> ShelfTitle(title, offers.tappable(remember { MutableInteractionSource() }, enabled = true, onTap = {}, onHold = onHold)) }
        } else if (titleAction == null) {
            ShelfTitle(title)
        } else {
            BesideOrUnder(gap = CasaSpace.medium, title = { ShelfTitle(title) }, action = titleAction)
        }
        val cardsOffer = menu?.onCards.takeUnless { byTouch() }
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyRow(
                state = state,
                modifier = rowModifier
                    .fillMaxWidth()
                    .remembersFocus(memory, restoreKey),
                /* Room for the focus ring and scale, which a lazy row would otherwise clip. The extra card
                   width at the end lets the last card scroll to a whole slot. */
                contentPadding = PaddingValues(
                    start = CasaSpace.control,
                    top = CasaSpace.control,
                    end = if (LocalWindowLayout.current.television) CasaSpace.control + cardWidth + CasaSpace.large else CasaSpace.large,
                    bottom = CasaSpace.control,
                ),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
            ) {
                items(items, key = { it.uri }, contentType = { "card" }) { item ->
                    val url = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S256) }
                    MediaCard(
                        item = item,
                        artUrl = url,
                        onClick = {
                            memory.opened(item.uri)
                            onItem(item)
                        },
                        modifier = Modifier.width(cardWidth)
                            /* A short title counts as standing beside the first card. */
                            .then(if (titleLink != null && item == items.first()) Modifier.focusProperties { start = FocusRequester.Cancel } else Modifier)
                            .then(memory.child(item.uri, restoreKey)),
                        secondLine = secondLine?.invoke(item),
                        source = source?.invoke(item),
                        lastAction = cardsOffer,
                    )
                }
            }
        }
    }
}

/* A title and what its list is sorted by. */
@Composable
internal fun BesideOrUnder(gap: Dp, title: @Composable () -> Unit, action: @Composable () -> Unit, modifier: Modifier = Modifier) {
    if (LocalWindowLayout.current.shelfActionsBelow) {
        Column(modifier = modifier) {
            title()
            action()
        }
    } else {
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            title()
            action()
        }
    }
}

/* Only a new order starts a shelf again; one composed again with the order it had (Back, scrolled back into
   view, a refresh) keeps its place. */
internal fun isNewOrder(order: String?, lastOrder: String?): Boolean = order != null && order != lastOrder

internal fun startsAgain(firstVisible: Int, order: String?, lastOrder: String?): Boolean =
    isNewOrder(order, lastOrder) && firstVisible > 0

/* The frame keeps content clear of the screen's right edge; shelves run on to it, so a row reads as continuing. */
fun Modifier.bleedToEnd(bleed: Dp) = layout { measurable, constraints ->
    val extra = bleed.roundToPx()
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
}

@Composable
private fun WithShelfMenu(menu: ShelfMenu?, title: @Composable (onHold: (() -> Unit)?, offers: Modifier) -> Unit) {
    if (menu == null) return title(null, Modifier)
    val label = stringResource(menu.label)
    val named = menu.actions.map { stringResource(it.label) to it.onClick }
    MenuAnchor(menu = { close -> ActionMenu(menu.actions, close) }, staysVisible = true) { open ->
        title(
            open,
            Modifier.semantics {
                onLongClick(label) { open(); true }
                customActions = named.map { (name, act) -> CustomAccessibilityAction(name) { act(); true } }
            },
        )
    }
}

@Composable
private fun ShelfTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = CasaType.rowTitle,
        color = CasaTheme.colors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = CasaSpace.control),
    )
}

/* Its text stands where a plain title's does and is as tall. */
@Composable
private fun LinkedShelfTitle(title: String, link: ShelfLink, canFocus: () -> Boolean, onHold: (() -> Unit)?, modifier: Modifier) {
    CasaSurface(
        onClick = link.open,
        onHold = onHold,
        modifier = (if (onHold == null) modifier else modifier.clickOrHold(link.open, onHold))
            .padding(start = CasaSpace.control - TextLinkRoom)
            .then(link.modifier)
            .focusProperties {
                this.canFocus = canFocus()
                start = FocusRequester.Cancel
                end = FocusRequester.Cancel
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.pill, outside = true),
        scale = ClickableSurfaceScale.None,
    ) {
        Row(modifier = Modifier.padding(start = TextLinkRoom), verticalAlignment = Alignment.CenterVertically) {
            Text(text = title, style = CasaType.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            CasaIcon(
                icon = AppIcons.OpensPage,
                contentDescription = null,
                tint = CasaTheme.colors.textSecondary,
                modifier = Modifier.size(titleChevronSize),
            )
        }
    }
}

@Composable
internal fun rememberSkeletonPulse(): State<Float> = rememberInfiniteTransition(label = "skeleton").animateFloat(
    initialValue = 0.5f,
    targetValue = 1f,
    animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
    label = "skeletonAlpha",
)

/*
 * Placeholders taller than the space they are given are cut off at its edge. Squeezed
 * into it instead, their rows are drawn on top of each other.
 */
internal fun Modifier.skeletonOverflow() = clipToBounds().wrapContentHeight(Alignment.Top, unbounded = true)

@Composable
fun SkeletonShelf(title: String?, modifier: Modifier = Modifier, cardWidth: Dp = MediaCardWidth) {
    val pulse by rememberSkeletonPulse()
    Column(
        modifier = modifier.graphicsLayer {
            alpha = pulse
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
    ) {
        if (title != null) {
            ShelfTitle(title)
        } else {
            SkeletonLine(CasaType.rowTitle, skeletonTitleWidth, CasaSpace.large * 0.75f, Modifier.padding(horizontal = CasaSpace.control))
        }
        Row(
            modifier = Modifier.padding(CasaSpace.control).wrapContentWidth(Alignment.Start, unbounded = true),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            repeat(SKELETON_CARDS) {
                Column {
                    Box(modifier = Modifier.size(cardWidth).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                    Spacer(modifier = Modifier.height(CasaSpace.control))
                    SkeletonLine(CasaType.body, cardWidth * 0.75f, CasaSpace.medium)
                    SkeletonLine(CasaType.caption, cardWidth / 2, CasaSpace.control)
                }
            }
        }
    }
}

/* A bar in place of a line of text, as tall as that line, so nothing moves when the text comes. */
@Composable
internal fun SkeletonLine(style: TextStyle, width: Dp, barHeight: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        Text(text = "", style = style)
        Box(modifier = Modifier.size(width, barHeight).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
    }
}

internal fun previewItem(type: MediaType, name: String, artists: String = "", year: Int? = null) = MediaItem(
    itemId = name,
    provider = "library",
    name = name,
    uri = "library://${type.name.lowercase()}/$name",
    mediaType = type,
    artists = if (artists.isEmpty()) emptyList() else listOf(MediaItem(itemId = artists, name = artists)),
    year = year,
)

internal val previewShelfItems = listOf(
    previewItem(MediaType.ALBUM, "Quiet Hours", "The Example Band"),
    previewItem(MediaType.TRACK, "Northern Lights", "The Example Band"),
    previewItem(MediaType.ARTIST, "The Extraordinarily Patient Lighthouse Keepers of Wenmouth"),
    previewItem(MediaType.PLAYLIST, "The Very Long Drive North"),
    previewItem(MediaType.RADIO, "Harbour FM"),
    previewItem(MediaType.ALBUM, "Untitled Sessions", year = 1984),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun MediaShelfPreview() {
    CasaAmpTheme {
        Column(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            MediaShelf(title = "Recently played", items = previewShelfItems, baseUrl = "", onItem = {})
            SkeletonShelf(title = "Recently added albums")
            SkeletonShelf(title = null)
        }
    }
}
