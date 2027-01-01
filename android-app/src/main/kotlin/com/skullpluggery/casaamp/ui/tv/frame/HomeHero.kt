/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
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
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.HeroDetails
import com.skullpluggery.casaamp.ui.common.LocalUnderBars
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.creditedOf
import com.skullpluggery.casaamp.ui.common.heroDetails
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.wordsChange
import com.skullpluggery.casaamp.ui.tv.item.Playing
import kotlin.math.abs
import kotlin.math.floor
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/* Around the words, for the ring that says they have focus. */
private val wordsRoomBeside = CasaSpace.small
private val wordsRoomAbove = CasaSpace.small / 2

private val dotSize = 6.dp
private val currentDotWidth = 18.dp
private const val DOT_ALPHA = 0.4f

/* What the button and the dots take under the words. */
internal val controlsHeight = CasaSpace.small / 2 + TouchTarget + CasaSpace.medium

/* What the emulator scripts look for. */
const val HERO_BUTTON_TAG = "hero-button"

class HomeHeroActions(val openPlaying: () -> Unit, val playPause: () -> Unit, val open: (MediaItem) -> Unit, val play: (MediaItem) -> Unit)

/* Which page of the hero shows besides, for the frame as well. */
@Stable
class HomeHeroPlace internal constructor(private val list: LazyListState, internal val pager: PagerState) : HeroPlace(list) {
    internal var underBars by mutableIntStateOf(0)
    internal val words = mutableStateMapOf<Int, IntSize>()

    override val position: Float get() = pager.currentPage + pager.currentPageOffsetFraction

    /* From one page to the next it grows or shrinks with the turn. */
    override val wordsSize: IntSize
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
            .fadingUnderTitle(place)
            .onKeyEvent { event ->
                val pager = place.pager
                val to = heroPageTo(pager.targetPage, pages.size, event.key) ?: return@onKeyEvent false
                /* A held key turns one page after the other, not all of them at once. */
                val held = event.nativeKeyEvent.repeatCount > 0 && pager.isScrollInProgress
                if (event.type == KeyEventType.KeyDown && to != pager.targetPage && !held) {
                    scope.launch { pager.animateScrollToPage(to, animationSpec = if (motion) CasaMotion.pageTurn() else CasaMotion.pictureOnlyFades) }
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
    HeroColumn(onSize, Modifier.clearAndSetSemantics { }) {
        HeroLine(text.label)
        AnimatedContent(targetState = text.title to text.byline, transitionSpec = { wordsChange(motion) }, label = "homeHeroWords") { (title, byline) ->
            Column {
                Text(
                    text = title,
                    style = layout.heroTitleStyle,
                    color = CasaTheme.colors.text,
                    maxLines = if (layout.homeHeroLow) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (byline.isNotEmpty()) HeroLine(byline)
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

@Composable
fun HomeHeroBackground(hero: HomeHero, playing: Playing, baseUrl: String, place: HomeHeroPlace, page: Int, focused: FocusedItem) {
    val urls = remember(hero, playing.now, baseUrl) {
        hero.pages.map { each ->
            when (each) {
                is HeroPage.Track -> playing.now?.artUrl(ArtSize.S1024)
                is HeroPage.Suggestion -> artworkUrl(baseUrl, each.item.art, ArtSize.S1024)
            }
        }
    }
    HeroBackground(urls, page, place, target = focused.target.collectAsStateWithLifecycle().value?.largeArt, onLoaded = focused::ready, onFailed = focused::failed)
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
