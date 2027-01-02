/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.HeroPictures
import com.skullpluggery.casaamp.theme.HomeHeroArt
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.edgeFade
import com.skullpluggery.casaamp.ui.common.topCut

/* The part of the width, from the content's start, that the text keeps to where the window is wider than a column. The
   artwork stays bright beside what the text takes of it. */
private const val WIDE_TEXT_WIDTH = 0.5f

/* Where a hero is that is the first item of `list`, for its words and the artwork behind the list. In pixels: `controls` is
   what stands under the words. */
@Stable
abstract class HeroPlace(private val list: LazyListState) {
    internal var height by mutableIntStateOf(0)
    internal var controls by mutableIntStateOf(0)
    internal val gone: Boolean get() = list.firstVisibleItemIndex > 0
    internal val scrolled: Int get() = list.firstVisibleItemScrollOffset
    internal abstract val position: Float
    internal abstract val wordsSize: IntSize
}

internal val WindowLayout.heroTitleStyle: TextStyle get() = if (compact) CasaType.screenTitle else CasaType.trackTitle

@Composable
internal fun HeroColumn(onSize: (IntSize) -> Unit, modifier: Modifier = Modifier, words: @Composable ColumnScope.() -> Unit) {
    val layout = LocalWindowLayout.current
    Column(
        modifier = Modifier
            .padding(horizontal = CasaSpace.control)
            .then(if (layout.compact) Modifier else Modifier.widthIn(max = (layout.width - layout.edges.start) * WIDE_TEXT_WIDTH))
            .onSizeChanged(onSize)
            .then(modifier),
        content = words,
    )
}

/* Over the title and under it. */
@Composable
internal fun HeroLine(text: String) = Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)

/* As the rest of the list does in `scrollEdges`, line by line: words that were gone sooner would leave an empty place over what follows
   wherever a finger lets the list rest. Only what is on the hero fades, not the artwork behind it, and only under a title that stands on
   nothing. */
@Composable
internal fun Modifier.fadingUnderTitle(place: HeroPlace): Modifier {
    if (!LocalWindowLayout.current.sectionsBelow) return this
    return graphicsLayer { compositingStrategy = if (place.scrolled > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
        .drawWithContent {
            drawContent()
            val top = if (place.gone) size.height else place.scrolled.toFloat()
            if (top > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = top, endY = top + minOf(top, edgeFade.toPx())), blendMode = BlendMode.DstIn)
        }
}

/* The hero fades by itself. */
internal fun LazyListState.topCutUnderHero(edge: Float, longest: Float): Float = if (firstVisibleItemIndex == 0) 0f else topCut(edge, longest)

/* Where a hero's text stands, for its shades. In pixels from the window's corner, where the hero's picture begins. */
@Stable
internal class HeroText(private val place: HeroPlace, private val above: Float, private val aboveText: Float, private val start: Float, private val width: Float, compact: Boolean) {
    val height: Float get() = above + place.height
    val top: Float get() = height - place.controls - place.wordsSize.height - aboveText
    val end: (() -> Float)? = if (compact) null else ({ (start + place.wordsSize.width) / width })
}

@Composable
internal fun rememberHeroText(place: HeroPlace): HeroText {
    val layout = LocalWindowLayout.current
    val barHeight = LocalFrame.current.barHeight
    val density = LocalDensity.current
    return remember(place, layout, barHeight, density) {
        with(density) { HeroText(place, (barHeight + ScrollRoom).toPx(), ScrollRoom.toPx(), (layout.edges.start + CasaSpace.control).toPx(), layout.width.toPx(), layout.compact) }
    }
}

/* A hero's artwork, from edge to edge of the window and up under the bar at the top. It stands behind the list, which
   is cut off under that bar, and moves with it. */
@Composable
internal fun HeroBackground(
    pictures: List<String?>,
    settled: Int,
    place: HeroPlace,
    target: String?,
    onLoaded: (url: String) -> Unit,
    onFailed: (url: String) -> Unit,
    covered: () -> Boolean = { false },
    hidden: () -> Boolean = { false },
    shown: HeroPictures = remember { HeroPictures() },
    shadedTop: Boolean = true,
    there: () -> Boolean = { true },
    card: ImageBitmap? = null,
) {
    val layout = LocalWindowLayout.current
    val text = rememberHeroText(place)
    HomeHeroArt(
        pages = pictures,
        settled = settled,
        position = place::position,
        target = target,
        onLoaded = onLoaded,
        onFailed = onFailed,
        height = text::height,
        textTop = text::top,
        scrolled = { if (place.gone) text.height else place.scrolled.toFloat() },
        modifier = Modifier.fromTheWindowsCorner(layout.width, layout.homeHeroHeight, start = layout.edges.start, top = LocalFrame.current.barHeight),
        barHasBacking = !layout.sectionsBelow,
        textEnd = text.end,
        covered = covered,
        hidden = hidden,
        pictures = shown,
        shadedTop = shadedTop,
        there = there,
        card = card,
    )
}

private fun Modifier.fromTheWindowsCorner(width: Dp, height: Dp, start: Dp, top: Dp) = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(width.roundToPx(), height.roundToPx()))
    layout(0, 0) { placeable.place(-start.roundToPx(), -top.roundToPx()) }
}
