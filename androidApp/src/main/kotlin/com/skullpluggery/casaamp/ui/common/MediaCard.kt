package com.skullpluggery.casaamp.ui.common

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

val MediaCardWidth = 160.dp
private val playGlyphSize = 36.dp
private val playIconSize = 22.dp
private val skeletonTitleWidth = 220.dp
private const val SKELETON_CARDS = 7

/* Room around each card for the focus ring and scale, which a lazy row would otherwise clip. */
private val shelfFocusRoom = 12.dp
private val nextCardPeek = 96.dp

private val MediaItem.playsOnClick get() = mediaType == MediaType.TRACK || mediaType == MediaType.RADIO

private fun shapeOf(item: MediaItem): Shape = if (item.mediaType == MediaType.ARTIST) CircleShape else CasaSpace.cardShape

@Composable
private fun secondLineOf(item: MediaItem): String = when (item.mediaType) {
    MediaType.PLAYLIST -> stringResource(R.string.card_playlist)
    MediaType.RADIO -> stringResource(R.string.card_radio)
    else -> item.artistNames.ifEmpty { item.year?.toString().orEmpty() }
}

@Composable
fun MediaCard(item: MediaItem, artUrl: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = shapeOf(item)
    val centred = item.mediaType == MediaType.ARTIST
    Column(modifier = modifier.width(MediaCardWidth)) {
        Surface(
            onClick = onClick,
            modifier = Modifier.size(MediaCardWidth),
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = CasaFocus.colors(),
            border = CasaFocus.border(shape),
            scale = CasaFocus.scale,
        ) {
            Artwork(url = artUrl, modifier = Modifier.size(MediaCardWidth), shape = shape)
            if (item.playsOnClick) PlayGlyph(modifier = Modifier.align(Alignment.BottomEnd).padding(CasaSpace.small))
        }
        Spacer(modifier = Modifier.height(CasaSpace.control))
        CardText(item.name, CasaType.body, CasaColors.text, centred)
        CardText(secondLineOf(item), CasaType.caption, CasaColors.textSecondary, centred)
    }
}

@Composable
private fun CardText(text: String, style: TextStyle, color: Color, centred: Boolean) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = if (centred) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PlayGlyph(modifier: Modifier) {
    Box(
        modifier = modifier.size(playGlyphSize).background(CasaColors.scrim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null, tint = CasaColors.text, modifier = Modifier.size(playIconSize))
    }
}

/* Scrolls a shelf only as far as needed to show the focused card with room for its focus ring,
   and on the trailing side part of the next card, so the row reads as going on. */
@OptIn(ExperimentalFoundationApi::class)
private class KeepInViewSpec(private val leading: Float, private val trailing: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val before = offset - leading
        val after = offset + size + trailing - containerSize
        return when {
            before < 0 -> before
            after > 0 -> minOf(after, before)
            else -> 0f
        }
    }
}

private class FocusedCard(var index: Int? = null)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaShelf(
    title: String,
    items: List<MediaItem>,
    baseUrl: String,
    onItem: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    /* The focused card is noted without state and only becomes the restore target when focus leaves
       the shelf or a card is opened, so moving along a shelf recomposes nothing. */
    var restoreIndex by rememberSaveable { mutableIntStateOf(0) }
    val focused = remember { FocusedCard() }
    val lastFocused = remember { FocusRequester() }
    val restoreTarget = restoreIndex.coerceAtMost(items.lastIndex)
    val density = LocalDensity.current
    val spec = remember(density) {
        with(density) { KeepInViewSpec(shelfFocusRoom.toPx(), nextCardPeek.toPx()) }
    }
    Column(modifier = modifier) {
        ShelfTitle(title)
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyRow(
                state = rememberLazyListState(),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (!it.hasFocus) focused.index?.let { restoreIndex = it } }
                    .focusRestorer(lastFocused)
                    .focusGroup(),
                contentPadding = PaddingValues(horizontal = shelfFocusRoom, vertical = shelfFocusRoom),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
            ) {
                itemsIndexed(items, key = { _, item -> item.uri }, contentType = { _, _ -> "card" }) { index, item ->
                    val url = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S256) }
                    MediaCard(
                        item = item,
                        artUrl = url,
                        onClick = {
                            restoreIndex = index
                            onItem(item)
                        },
                        modifier = Modifier
                            .onFocusChanged { if (it.hasFocus) focused.index = index }
                            .then(if (index == restoreTarget) Modifier.focusRequester(lastFocused) else Modifier),
                    )
                }
            }
        }
    }
}

/* Where a shelf's cards start below its top: a fixed title height keeps it exact whatever the font metrics. */
@Composable
fun mediaShelfCardTop(): Dp = shelfTitleHeight() + shelfFocusRoom

@Composable
private fun shelfTitleHeight(): Dp = with(LocalDensity.current) { CasaType.rowTitle.lineHeight.toDp() }

@Composable
private fun ShelfTitle(title: String) {
    Text(
        text = title,
        style = CasaType.rowTitle,
        color = CasaColors.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = shelfFocusRoom).height(shelfTitleHeight()),
    )
}

@Composable
fun SkeletonShelf(title: String?, modifier: Modifier = Modifier) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "skeletonAlpha",
    )
    Column(modifier = modifier.graphicsLayer { alpha = pulse }) {
        if (title != null) {
            ShelfTitle(title)
        } else {
            Box(
                modifier = Modifier.padding(horizontal = shelfFocusRoom).height(shelfTitleHeight()),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(modifier = Modifier.size(skeletonTitleWidth, CasaSpace.large * 0.75f).background(CasaColors.glass, CasaSpace.cardShape))
            }
        }
        Row(
            modifier = Modifier.padding(shelfFocusRoom),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            repeat(SKELETON_CARDS) {
                Column {
                    Box(modifier = Modifier.size(MediaCardWidth).background(CasaColors.glass, CasaSpace.cardShape))
                    Spacer(modifier = Modifier.height(CasaSpace.control))
                    Box(modifier = Modifier.size(MediaCardWidth * 0.75f, CasaSpace.medium).background(CasaColors.glass, CasaSpace.cardShape))
                    Spacer(modifier = Modifier.height(CasaSpace.small))
                    Box(modifier = Modifier.size(MediaCardWidth / 2, CasaSpace.control).background(CasaColors.glass, CasaSpace.cardShape))
                }
            }
        }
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
        Column(modifier = Modifier.background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
            MediaShelf(title = "Recently played", items = previewShelfItems, baseUrl = "", onItem = {})
            SkeletonShelf(title = "Recently added albums")
            SkeletonShelf(title = null)
        }
    }
}
