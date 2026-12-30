/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file app/src/main/kotlin/com/mochyy/mochymusic/ui/component/HeroCarousel.kt
 * (heroLabelSwap: how the words change), licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026:
 * used for the title and the artist together, and not with reduced effects.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.HeroPage
import com.skullpluggery.casaamp.core.playback.HomeHero
import com.skullpluggery.casaamp.core.playback.heroPageAfter
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.HomeHeroArt
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.HeroDetails
import com.skullpluggery.casaamp.ui.common.LocalUnderBars
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.creditedOf
import com.skullpluggery.casaamp.ui.common.heroDetails
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.item.Playing
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/* The hero's own spaces; its height is WindowLayout's. */
private const val WIDE_TEXT_WIDTH = 0.5f

/* Around the words, for the ring that says they have focus. */
private val wordsRoomBeside = CasaSpace.small
private val wordsRoomAbove = CasaSpace.small / 2

private val dotSize = 6.dp
private val currentDotWidth = 18.dp
private const val DOT_ALPHA = 0.4f

/* What the button and the dots take under the words. */
internal val controlsHeight = CasaSpace.small / 2 + TouchTarget + CasaSpace.medium

/* The part of the width, from the content's start, that the text keeps to where the window is wider than a column. The
   artwork stays bright beside what the text takes of it. */
private val WindowLayout.heroTextWidth: Float? get() = WIDE_TEXT_WIDTH.takeUnless { compact }

/* The strip under a title that stands on nothing, in which what scrolls there fades, line by line: words that were gone sooner would leave
   an empty place over the shelves wherever a finger lets the list rest. */
private val fadeUnderTitle = 32.dp

private const val FADE_MILLIS = 300

/* What the emulator scripts look for. */
const val HERO_BUTTON_TAG = "hero-button"

class HomeHeroActions(val openPlaying: () -> Unit, val playPause: () -> Unit, val open: (MediaItem) -> Unit, val play: (MediaItem) -> Unit)

/* Which page of the hero shows and where the hero is, for its words, the artwork behind the list and the frame. In pixels. */
@Stable
class HomeHeroPlace internal constructor(private val list: LazyListState, internal val pager: PagerState) {
    internal var height by mutableIntStateOf(0)
    internal var controls by mutableIntStateOf(0)
    internal var underBars by mutableIntStateOf(0)
    internal val words = mutableStateMapOf<Int, IntSize>()
    internal val gone: Boolean get() = list.firstVisibleItemIndex > 0
    internal val scrolled: Int get() = list.firstVisibleItemScrollOffset

    internal val position: Float get() = pager.currentPage + pager.currentPageOffsetFraction

    /* From one page to the next it grows or shrinks with the turn. */
    internal val wordsSize: IntSize
        get() {
            val page = floor(position).toInt()
            val from = words[page] ?: IntSize.Zero
            val to = words[page + 1] ?: return from
            val turned = position - page
            return IntSize(lerp(from.width, to.width, turned), lerp(from.height, to.height, turned))
        }

    /* Null until the hero has been laid out. */
    internal val inView: Boolean? get() = when {
        gone -> false
        height == 0 -> null
        else -> heroInView(height, controls, scrolled, viewport = list.layoutInfo.viewportSize.height - underBars)
    }
}

/* Whether its button, at its lower end, can be seen whole: not under the bar at the top, nor still under the lower edge in a
   very low window. */
internal fun heroInView(height: Int, controls: Int, scrolled: Int, viewport: Int): Boolean = scrolled <= height - controls && height - scrolled <= viewport

/* The page a key turns to from the one at `page` of `pages`; the first and the last stay. Null for a key that is not the hero's. */
internal fun heroPageTo(page: Int, pages: Int, key: Key): Int? = when (key) {
    Key.DirectionLeft -> page - 1
    Key.DirectionRight -> page + 1
    else -> null
}?.coerceIn(0, pages - 1)

@Composable
private fun detailsLine(details: HeroDetails): String =
    (listOfNotNull(details.kind?.let { stringResource(it) }) + details.parts).joinToString(DETAIL_SEPARATOR)

private class KnownPages(var pages: List<HeroPage>)

/* The place is known with the page that shows, or that is being turned to. */
@Composable
fun rememberHomeHeroPlace(list: LazyListState, pages: List<HeroPage>): Pair<HomeHeroPlace, Int> {
    val count by rememberUpdatedState(pages.size)
    val pager = rememberPagerState { count.coerceAtLeast(1) }
    val known = remember { KnownPages(pages) }
    val moved = known.pages.map { it.key } != pages.map { it.key }
    val page = if (moved) heroPageAfter(known.pages, pages, pager.targetPage) else pager.targetPage
    /* Before the pager is laid out with the new pages, so that it never shows another one for a frame. */
    SideEffect {
        if (moved) pager.requestScrollToPage(page)
        known.pages = pages
    }
    val place = remember(list, pager) { HomeHeroPlace(list, pager) }
    val under = with(LocalDensity.current) { LocalUnderBars.current.run { top + bottom }.roundToPx() }
    SideEffect { place.underBars = under }
    return place to page
}

@Composable
fun HeroInViewEffect(place: HomeHeroPlace, page: Int) {
    val frame = LocalFrame.current
    LaunchedEffect(frame, place) { snapshotFlow { place.inView }.filterNotNull().collect { frame.heroInView = it } }
    SideEffect { frame.heroPage = page }
}

@Composable
fun NoHeroEffect() {
    val frame = LocalFrame.current
    LaunchedEffect(frame) { frame.heroInView = false }
}

private class Shown(val label: String, val title: String, val byline: String, val playing: Boolean, val starting: Boolean, val onOpen: () -> Unit, val onButton: () -> Unit)

@Composable
private fun shown(page: HeroPage, silentHere: Boolean, actions: HomeHeroActions): Shown = when (page) {
    is HeroPage.Track -> Shown(
        label = stringResource(if (page.showsStarting) R.string.playback_starting else if (page.isPlaying) R.string.queue_now_playing else R.string.speaker_paused),
        title = page.title,
        byline = if (silentHere) stringResource(R.string.speaker_silent_here) else page.byline,
        playing = page.isPlaying,
        starting = page.showsStarting,
        onOpen = actions.openPlaying,
        onButton = actions.playPause,
    )
    is HeroPage.Suggestion -> Shown(
        label = page.shelf,
        title = page.item.name,
        byline = detailsLine(heroDetails(creditedOf(page.item))),
        playing = false,
        starting = page.showsStarting,
        onOpen = { actions.open(page.item) },
        onButton = { actions.play(page.item) },
    )
}

/* Home's hero, as the first item of its list: the artwork is behind the list (see HomeHeroBackground), this is the words of
   each page and, under them, the one button and at the other side the dots, which stay where they are while the pages turn. A finger turns
   them and opens what a page shows by a touch anywhere but on the button. With keys Left and Right turn them from either
   of the two stops, which stand one above the other: the words open what they name, the button plays. Whichever way focus
   comes in, it comes to the button. */
@Composable
fun HomeHeroItem(hero: HomeHero, silentHere: Boolean, playing: Playing, place: HomeHeroPlace, page: Int, actions: HomeHeroActions, modifier: Modifier = Modifier) {
    val height = LocalWindowLayout.current.homeHeroItemHeight(above = LocalFrame.current.barHeight + ScrollRoom)
    val pages = hero.pages
    val button = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { place.height = it.height }
            .heightIn(min = height)
            .then(if (LocalWindowLayout.current.sectionsBelow) Modifier.fadingUnderTitle(place) else Modifier)
            .onKeyEvent { event ->
                val pager = place.pager
                val to = heroPageTo(pager.targetPage, pages.size, event.key) ?: return@onKeyEvent false
                /* A held key turns one page after the other, not all of them at once. */
                val held = event.nativeKeyEvent.repeatCount > 0 && pager.isScrollInProgress
                if (event.type == KeyEventType.KeyDown && to != pager.targetPage && !held) {
                    scope.launch { pager.animateScrollToPage(to, animationSpec = if (motion) CasaMotion.pageTurn() else tween(FADE_MILLIS)) }
                }
                true
            }
            .focusProperties { onEnter = { button.requestFocus() } }
            .focusGroup(),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (pages.isEmpty()) return@Box
        val current = shown(pages[page.coerceAtMost(pages.lastIndex)], silentHere, actions)
        Column {
            HorizontalPager(state = place.pager, beyondViewportPageCount = 1, verticalAlignment = Alignment.Bottom, userScrollEnabled = pages.size > 1) { index ->
                val turned = pages.getOrNull(index) ?: return@HorizontalPager
                val text = shown(turned, silentHere, actions)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = (height - controlsHeight).coerceAtLeast(0.dp))
                        .tappable(remember { MutableInteractionSource() }, enabled = true, onTap = text.onOpen)
                        .turning(index, place, motion),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    HeroWords(text, playing.takeIf { turned is HeroPage.Track }, onSize = { place.words[index] = it })
                }
            }
            Row(
                modifier = Modifier.onSizeChanged { place.controls = it.height }.heightIn(min = controlsHeight).fillMaxWidth().padding(start = CasaSpace.control, end = CasaSpace.control + LocalWindowLayout.current.edges.end, top = CasaSpace.small / 2, bottom = CasaSpace.medium),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlayButton(current.playing, current.starting, current.onButton, Modifier.focusRequester(button))
                if (pages.size > 1) PageDots(page, pages.size)
            }
        }
        WordsStop(current, place, page)
    }
}

/* Only the words fade, not the artwork behind them. */
private fun Modifier.fadingUnderTitle(place: HomeHeroPlace) = graphicsLayer { compositingStrategy = if (place.scrolled > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        val top = if (place.gone) size.height else place.scrolled.toFloat()
        if (top > 0f) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = top, endY = top + minOf(top, fadeUnderTitle.toPx())), blendMode = BlendMode.DstIn)
    }

/* The page's words go less far than the page, and further than its picture; the words of two pages are never over each
   other. Without `motion` they stay in place and only fade. */
private fun Modifier.turning(index: Int, place: HomeHeroPlace, motion: Boolean) = graphicsLayer {
    val offset = index - place.position
    translationX = offset * size.width * ((if (motion) CasaMotion.WORDS_TRAVEL else 0f) - 1f)
    alpha = (1f - abs(offset) * CasaMotion.WORDS_GONE).coerceIn(0f, 1f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

@Composable
private fun HeroWords(text: Shown, playing: Playing?, onSize: (IntSize) -> Unit) {
    val layout = LocalWindowLayout.current
    val motion = LocalEffects.current.motion
    val colors = CasaTheme.colors
    Column(
        modifier = Modifier
            .padding(horizontal = CasaSpace.control)
            .then(layout.heroTextWidth?.let { Modifier.widthIn(max = (layout.width - layout.edges.start) * it) } ?: Modifier)
            .onSizeChanged(onSize)
            .clearAndSetSemantics { },
    ) {
        Text(text = text.label, style = CasaType.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        AnimatedContent(targetState = text.title to text.byline, transitionSpec = { if (motion) wordsChange() else atOnce() }, label = "homeHeroWords") { (title, byline) ->
            Column {
                Text(
                    text = title,
                    style = if (layout.compact) CasaType.screenTitle else CasaType.trackTitle,
                    color = colors.text,
                    maxLines = if (layout.homeHeroLow) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (byline.isNotEmpty()) Text(text = byline, style = CasaType.body, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        /* Its room is there on every page, so the words of all of them stand at one height. */
        Box(modifier = Modifier.padding(top = CasaSpace.small / 2).heightIn(min = PlayedLineHeight)) {
            playing?.now?.let { PlayedLine(it, playing.position) }
        }
    }
}

/* Where the words of the page in view have focus. It lies over the pager, so that turning the page moves no focus, and
   lets a finger through to it. For a screen reader it is the words. */
@Composable
private fun WordsStop(text: Shown, place: HomeHeroPlace, page: Int) {
    val shape = CasaTheme.shapes.thumb
    val description = listOf(text.label, text.title, text.byline).filter { it.isNotEmpty() }.joinToString()
    CasaSurface(
        onClick = text.onOpen,
        pressable = false,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = CasaFocus.clear(),
        border = CasaFocus.border(shape),
        scale = CasaFocus.still,
        modifier = Modifier.semantics { contentDescription = description }.layout { measurable, constraints ->
            val beside = wordsRoomBeside.roundToPx()
            val above = wordsRoomAbove.roundToPx()
            val words = place.words[page] ?: IntSize.Zero
            val stop = measurable.measure(Constraints.fixed((words.width + beside * 2).coerceAtMost(constraints.maxWidth), words.height + above * 2))
            layout(stop.width, stop.height + place.controls - above) { stop.place(CasaSpace.control.roundToPx() - beside, 0) }
        },
    ) {}
}

@Composable
private fun PageDots(current: Int, pages: Int) {
    val label = stringResource(R.string.home_hero_page, current + 1, pages)
    val motion = LocalEffects.current.motion
    Row(modifier = Modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(dotSize), verticalAlignment = Alignment.CenterVertically) {
        repeat(pages) { page ->
            val width by animateDpAsState(if (page == current) currentDotWidth else dotSize, if (motion) CasaMotion.markLeads() else snap(), label = "homeHeroDot")
            Spacer(Modifier.size(width, dotSize).background(CasaTheme.colors.text.copy(alpha = if (page == current) 1f else DOT_ALPHA), CircleShape))
        }
    }
}

/* A finger that lands just beside the button means it, not the hero under it. */
@Composable
private fun PlayButton(playing: Boolean, starting: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = CasaTheme.colors
    val (icon, label) = playPauseFace(playing, starting)
    Box(
        modifier = Modifier.heightIn(min = TouchTarget).tappable(remember { MutableInteractionSource() }, enabled = true, onTap = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CasaPill(
            text = stringResource(if (starting) R.string.playback_starting else label),
            icon = icon.takeUnless { starting },
            onClick = onClick,
            colors = CasaFocus.colors(container = colors.text.copy(alpha = BUTTON_ALPHA), content = colors.background),
            modifier = modifier.testTag(HERO_BUTTON_TAG),
        )
    }
}

private const val BUTTON_ALPHA = 0.8f

/* The new words rise into place while the old ones leave upward. */
private fun <S> AnimatedContentTransitionScope<S>.wordsChange(): ContentTransform =
    (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) { it / 3 } + fadeIn(tween(220)))
        .togetherWith(slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(140)))
        .using(SizeTransform(clip = false))

private fun <S> AnimatedContentTransitionScope<S>.atOnce(): ContentTransform =
    (EnterTransition.None togetherWith ExitTransition.None).using(null)

/* The hero's artwork, from edge to edge of the window and up under the bar at the top. It stands behind the list, which
   is cut off under that bar, and moves with it. */
@Composable
fun HomeHeroBackground(hero: HomeHero, playing: Playing, baseUrl: String, place: HomeHeroPlace, page: Int, focused: FocusedItem) {
    val layout = LocalWindowLayout.current
    val density = LocalDensity.current
    val barHeight = LocalFrame.current.barHeight
    val above = with(density) { (barHeight + ScrollRoom).toPx() }
    val aboveText = with(density) { ScrollRoom.toPx() }
    val start = with(density) { (layout.edges.start + CasaSpace.control).toPx() }
    val width = with(density) { layout.width.toPx() }
    val urls = remember(hero, playing.now, baseUrl) {
        hero.pages.map { each ->
            when (each) {
                is HeroPage.Track -> playing.now?.artUrl(ArtSize.S1024)
                is HeroPage.Suggestion -> artworkUrl(baseUrl, each.item.art, ArtSize.S1024)
            }
        }
    }
    HomeHeroArt(
        pages = urls,
        settled = page,
        position = place::position,
        target = focused.target.collectAsStateWithLifecycle().value?.largeArt,
        onLoaded = focused::ready,
        onFailed = focused::failed,
        height = { above + place.height },
        textTop = { above + place.height - place.controls - place.wordsSize.height - aboveText },
        scrolled = { if (place.gone) above + place.height else place.scrolled.toFloat() },
        modifier = Modifier.fromTheWindowsCorner(layout.width, layout.homeHeroHeight, start = layout.edges.start, top = barHeight),
        barHasBacking = !layout.sectionsBelow,
        textEnd = if (layout.compact) null else ({ (start + place.wordsSize.width) / width }),
    )
}

private fun Modifier.fromTheWindowsCorner(width: Dp, height: Dp, start: Dp, top: Dp) = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(width.roundToPx(), height.roundToPx()))
    layout(0, 0) { placeable.place(-start.roundToPx(), -top.roundToPx()) }
}

/* The artwork and colors of the page in view are the hero's; on the first page, while a track is there, the track's are. */
@Composable
fun SuggestedItemEffect(page: HeroPage?, focused: FocusedItem) {
    val item = (page as? HeroPage.Suggestion)?.item ?: return
    DisposableEffect(focused, item) {
        val owner = Any()
        focused.focused(item, owner)
        onDispose { focused.unfocused(owner) }
    }
}
