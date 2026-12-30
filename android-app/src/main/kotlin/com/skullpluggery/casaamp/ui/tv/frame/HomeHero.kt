/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, file app/src/main/kotlin/com/mochyy/mochymusic/ui/component/HeroCarousel.kt
 * (heroLabelSwap: how the words change), licensed under the GNU General Public License, version 3. Changed for CasaAmp:
 * used for the title and the artist together, and not with reduced effects.
 */
package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.HomeHero
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.HomeHeroArt
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.heroDetails
import com.skullpluggery.casaamp.ui.common.playPauseFace
import com.skullpluggery.casaamp.ui.common.tappable
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.item.Playing
import kotlinx.coroutines.flow.filterNotNull

/* The hero's own spaces; its height is WindowLayout's. */
private val underButton = CasaSpace.medium
private const val LOW_TEXT_WIDTH = 0.45f
private const val WIDE_TEXT_WIDTH = 0.5f

/* The part of the width, from the content's start, that the text keeps to where the window is wider than a column. The
   artwork stays bright beside what the text takes of it. */
private val WindowLayout.heroTextWidth: Float? get() = if (homeHeroLow) LOW_TEXT_WIDTH else WIDE_TEXT_WIDTH.takeUnless { compact }

/* The scroll over which the text is gone, as a part of the hero's height: before it runs under the bar at the top. */
private const val TEXT_GONE_BY = 0.4f

class HomeHeroActions(val openPlaying: () -> Unit, val playPause: () -> Unit, val open: (MediaItem) -> Unit, val play: (MediaItem) -> Unit)

/* What the artwork behind the list needs to know of the hero in it, in pixels. */
@Stable
class HomeHeroPlace(private val list: LazyListState) {
    internal var height by mutableIntStateOf(0)
    internal var textSize by mutableStateOf(IntSize.Zero)
    internal val gone: Boolean get() = list.firstVisibleItemIndex > 0
    internal val scrolled: Int get() = list.firstVisibleItemScrollOffset
    internal val textAlpha: Float get() = if (gone) 0f else heroTextAlpha(height, scrolled)

    /* Null until the hero has been laid out. */
    internal val inView: Boolean? get() = when {
        gone -> false
        height == 0 -> null
        else -> heroInView(height, scrolled, viewport = list.layoutInfo.viewportSize.height)
    }
}

internal fun heroTextAlpha(height: Int, scrolled: Int): Float = (1f - scrolled / (height * TEXT_GONE_BY).coerceAtLeast(1f)).coerceIn(0f, 1f)

/* Whether its button, at its lower end, can be seen: not faded out, nor still under the lower edge in a very low window. */
internal fun heroInView(height: Int, scrolled: Int, viewport: Int): Boolean = heroTextAlpha(height, scrolled) > 0f && height - scrolled <= viewport

@Composable
fun HeroInViewEffect(place: HomeHeroPlace) {
    val frame = LocalFrame.current
    LaunchedEffect(frame, place) { snapshotFlow { place.inView }.filterNotNull().collect { frame.heroInView = it } }
}

@Composable
fun NoHeroEffect() {
    val frame = LocalFrame.current
    LaunchedEffect(frame) { frame.heroInView = false }
}

private class Shown(val label: String, val title: String, val byline: String, val playing: Boolean, val starting: Boolean, val opens: String?, val onOpen: () -> Unit, val onButton: () -> Unit)

@Composable
private fun shown(hero: HomeHero, silentHere: Boolean, actions: HomeHeroActions): Shown? = when (hero) {
    HomeHero.Awaited -> null
    is HomeHero.Track -> Shown(
        label = stringResource(if (hero.showsStarting) R.string.playback_starting else if (hero.isPlaying) R.string.queue_now_playing else R.string.speaker_paused),
        title = hero.title,
        byline = if (silentHere) stringResource(R.string.speaker_silent_here) else hero.byline,
        playing = hero.isPlaying,
        starting = hero.showsStarting,
        opens = stringResource(R.string.queue_now_playing),
        onOpen = actions.openPlaying,
        onButton = actions.playPause,
    )
    is HomeHero.Suggestion -> Shown(
        label = hero.shelf,
        title = hero.item.name,
        byline = detailsLine(heroDetails(hero.item)),
        playing = false,
        starting = hero.showsStarting,
        opens = null,
        onOpen = { actions.open(hero.item) },
        onButton = { actions.play(hero.item) },
    )
}

/* Home's own hero on a device used by touch, as the first item of its list: the artwork is behind the list (see
   HomeHeroBackground), this is the text and the one button on it. Touching it anywhere else opens what it shows. */
@Composable
fun HomeHeroItem(hero: HomeHero, silentHere: Boolean, playing: Playing?, place: HomeHeroPlace, actions: HomeHeroActions) {
    val height = LocalWindowLayout.current.homeHeroItemHeight(above = LocalFrame.current.barHeight + ScrollRoom)
    val text = shown(hero, silentHere, actions)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { place.height = it.height }
            .heightIn(min = height)
            .then(if (text == null) Modifier else Modifier.tappable(remember { MutableInteractionSource() }, enabled = true, onTap = text.onOpen))
            .graphicsLayer { alpha = place.textAlpha },
        contentAlignment = Alignment.BottomStart,
    ) {
        if (text != null) HeroWords(text, playing.takeIf { hero is HomeHero.Track }, Modifier.onSizeChanged { place.textSize = it })
    }
}

@Composable
private fun HeroWords(text: Shown, playing: Playing?, modifier: Modifier) {
    val layout = LocalWindowLayout.current
    val motion = LocalEffects.current.motion
    val colors = CasaTheme.colors
    Column(modifier = modifier.padding(start = CasaSpace.control, end = CasaSpace.control, bottom = underButton).then(layout.heroTextWidth?.let { Modifier.widthIn(max = (layout.width - layout.edges.start) * it) } ?: Modifier)) {
        Column(
            modifier = Modifier.semantics(mergeDescendants = true) {
                onClick(label = text.opens) {
                    text.onOpen()
                    true
                }
            },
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
        }
        playing?.now?.let { PlayedLine(it, playing.position, Modifier.padding(top = CasaSpace.small, end = layout.edges.end)) }
        PlayButton(text.playing, text.starting, text.onButton)
    }
}

/* A finger that lands just beside the button means it, not the hero under it. */
@Composable
private fun PlayButton(playing: Boolean, starting: Boolean, onClick: () -> Unit) {
    val colors = CasaTheme.colors
    val (icon, label) = playPauseFace(playing, starting)
    Box(
        modifier = Modifier.padding(top = CasaSpace.small).heightIn(min = TouchTarget).tappable(remember { MutableInteractionSource() }, enabled = true, onTap = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CasaPill(
            text = stringResource(if (starting) R.string.library_loading else label),
            icon = icon.takeUnless { starting },
            onClick = onClick,
            colors = CasaFocus.colors(container = colors.text.copy(alpha = BUTTON_ALPHA), content = colors.background),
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
fun HomeHeroBackground(place: HomeHeroPlace, focused: FocusedItem) {
    val layout = LocalWindowLayout.current
    val density = LocalDensity.current
    val barHeight = LocalFrame.current.barHeight
    val target by focused.target.collectAsStateWithLifecycle()
    val shown by focused.shown.collectAsStateWithLifecycle()
    val above = with(density) { (barHeight + ScrollRoom).toPx() }
    val underText = with(density) { ScrollRoom.toPx() }
    val start = with(density) { layout.edges.start.toPx() }
    val width = with(density) { layout.width.toPx() }
    HomeHeroArt(
        targetUrl = target?.largeArt,
        shownUrl = shown?.largeArt,
        onLoaded = focused::ready,
        onFailed = focused::failed,
        height = { above + place.height },
        textTop = { above + place.height - place.textSize.height - underText },
        scrolled = { if (place.gone) above + place.height else place.scrolled.toFloat() },
        modifier = Modifier.fromTheWindowsCorner(layout.width, layout.homeHeroHeight, start = layout.edges.start, top = barHeight),
        barHasBacking = !layout.sectionsBelow,
        textEnd = if (layout.compact) null else ({ (start + place.textSize.width) / width }),
    )
}

private fun Modifier.fromTheWindowsCorner(width: Dp, height: Dp, start: Dp, top: Dp) = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints.fixed(width.roundToPx(), height.roundToPx()))
    layout(0, 0) { placeable.place(-start.roundToPx(), -top.roundToPx()) }
}

/* The suggested item's artwork and colors are the hero's; while a track is there, the track's are. */
@Composable
fun SuggestedItemEffect(hero: HomeHero?, focused: FocusedItem) {
    val item = (hero as? HomeHero.Suggestion)?.item ?: return
    DisposableEffect(focused, item) {
        val owner = Any()
        focused.focused(item, owner)
        onDispose { focused.unfocused(owner) }
    }
}
