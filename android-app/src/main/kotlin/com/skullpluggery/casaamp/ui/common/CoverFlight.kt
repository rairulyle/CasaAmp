package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.BackdropRides
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.HeroLook
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.PageArt
import com.skullpluggery.casaamp.theme.SteadyColors
import com.skullpluggery.casaamp.theme.heroLook
import com.skullpluggery.casaamp.theme.pictureAtHand
import com.skullpluggery.casaamp.theme.preloadArtwork
import kotlin.random.Random
import kotlinx.coroutines.launch

/* The card each page was opened from, by the page's uri. One item can stand on a screen more than once, and two covers
   with one key would fight for the flight. */
@Stable
internal class OpenedCards {
    private val cards = mutableStateMapOf<String, Long>()

    fun opened(page: String, card: Long) {
        cards[page] = card
    }

    fun hasCardOf(page: String): Boolean = page in cards

    fun isFrom(page: String, card: Long): Boolean = cards[page] == card
}

/* One flight between a card and a page with a hero, as either of them sees it. */
@Stable
internal class HeroFlight(val modifier: Modifier, private val flying: () -> Boolean, private val widths: () -> Pair<Int, Int>?) {
    val inFlight: Boolean get() = flying()

    /* How much of the hero's look a picture this wide has: the one that is drawn on the way is always the one it goes to, and that
       starts out as the other. By its size and not by the time, as it can set out a few frames after the pages do. Null while
       nothing flies. */
    fun strengthAt(width: Float): Float? = if (flying()) widths()?.let { (card, hero) -> partOfWay(width, card, hero) } else null
}

internal fun partOfWay(width: Float, card: Int, hero: Int): Float = if (hero <= card) 1f else ((width - card) / (hero - card)).coerceIn(0f, 1f)

@Stable
internal class CoverFlight(private val shared: SharedTransitionScope, val opened: OpenedCards, private val flies: () -> Boolean, private val held: () -> Boolean, val colorsOf: (MediaItem) -> String?) {
    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = flies()
    }

    private val bounds = BoundsTransform { from, to -> if (to.width >= from.width) CasaMotion.coverGrows else if (held()) CasaMotion.coverReturnsHeld else CasaMotion.coverReturns }

    /* By the uri of their page, for the cards that take their pictures back. */
    val heroes = mutableStateMapOf<String, HeroLook>()

    /* How wide that card's picture is, and its page's hero. */
    val cardWidths = mutableStateMapOf<String, Int>()
    val heroWidths = mutableStateMapOf<String, Int>()

    @Composable
    fun heroFlight(page: String, onPage: Boolean): HeroFlight = with(shared) {
        val scope = LocalNavAnimatedContentScope.current
        val state = rememberSharedContentState(page, config)
        remember(state, scope, page) {
            HeroFlight(Modifier.sharedElement(state, scope, boundsTransform = bounds), { flies() && state.isMatchFound && scope.transition.run { currentState != targetState } }, { cardWidths[page]?.let { card -> heroWidths[page]?.let { hero -> card to hero } } })
        }
    }

    /* How much of the way to the page has been gone, as the page sees it or what it was opened from. */
    @Composable
    fun wayToPage(onPage: Boolean): State<Float> = LocalNavAnimatedContentScope.current.transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.Visible == onPage) CasaMotion.coverBecomesHero else if (held()) CasaMotion.heroBecomesCoverHeld else CasaMotion.heroBecomesCover },
        label = "wayToPage",
    ) { if (it == EnterExitState.Visible == onPage) 1f else 0f }

    /* Stands over the picture that flies, and fades with its page. */
    @Composable
    fun Modifier.overFlight(): Modifier = with(shared) {
        with(LocalNavAnimatedContentScope.current) { renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f).animateEnterExit(fadeIn(CasaMotion.flightFills), fadeOut(CasaMotion.flightClears)) }
    }

    @Composable
    fun Modifier.flies(page: String): Modifier = with(shared) {
        sharedElement(rememberSharedContentState(page, config), LocalNavAnimatedContentScope.current, boundsTransform = bounds)
    }
}

private val LocalCoverFlight = staticCompositionLocalOf<CoverFlight?> { null }

/* The uri of the page this is on, while that page has a cover for one to grow into. */
internal val LocalCoverPage = staticCompositionLocalOf<String?> { null }

/* `flies` says whether covers may: not while a finger carries the page they are on. Without motion they stay where they are. `held`
   says whether a finger takes them back. `colorsOf` tells the artwork that an item's page will have its colors from. */
@Composable
internal fun CoverFlights(flies: () -> Boolean, held: () -> Boolean, colorsOf: (MediaItem) -> String?, pages: @Composable () -> Unit) {
    val opened = remember { OpenedCards() }
    val may by rememberUpdatedState(flies)
    val finger by rememberUpdatedState(held)
    val colors by rememberUpdatedState(colorsOf)
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    SharedTransitionLayout {
        val flight = remember(this) { CoverFlight(this, opened, flies = { motion && may() }, held = { finger() }, colorsOf = { colors(it) }) }
        CompositionLocalProvider(LocalCoverFlight provides flight, content = pages)
    }
}

/* Tells of a page, by its uri, whether a card's cover flew into it, or its picture into the hero. */
@Composable
internal fun rememberFlown(): (page: String) -> Boolean {
    val opened = LocalCoverFlight.current?.opened
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    return remember(opened) { { page -> motion && opened?.hasCardOf(page) == true } }
}

/* Has the color behind the pages come and go with the flight into the page this is on, and `page` have its colors, of its `art`, from
   the start. `behind` is the artwork that the page under it has its colors from. */
@Composable
internal fun PageColorsFly(art: PageArt?, behind: () -> String?, page: @Composable () -> Unit) {
    val flight = LocalCoverFlight.current
    val uri = LocalCoverPage.current
    if (flight == null || uri == null || !flight.opened.hasCardOf(uri) || !LocalEffects.current.motion) return page()
    val transition = LocalNavAnimatedContentScope.current.transition
    val way = flight.wayToPage(onPage = true)
    BackdropRides(there = way::value, moving = { transition.currentState != transition.targetState }, leaving = transition.targetState == EnterExitState.PostExit, art = art, behind = behind())
    val comes = transition.targetState == EnterExitState.Visible && transition.currentState == EnterExitState.PreEnter
    SteadyColors(leaves = false, comes = comes && art != null, art = art?.small, page)
}

/* Whether the page this is on is the one in front. It is no longer from the start of a change to another, as a finger that swipes back takes
   it from the window's top at once. */
@Composable
internal fun pageInFront(): () -> Boolean {
    if (LocalCoverFlight.current == null) return { true }
    val transition = LocalNavAnimatedContentScope.current.transition
    return { transition.targetState == EnterExitState.Visible }
}

/* The cover of a card: `opens` is told before the card opens its page. */
internal class CardCover(val modifier: Modifier, val opens: () -> Unit)

@Composable
internal fun rememberCardCover(item: MediaItem, artUrl: String?): CardCover {
    val uri = item.uri
    val flight = LocalCoverFlight.current ?: return remember { CardCover(Modifier) {} }
    val card = rememberSaveable { Random.nextLong() }
    val modifier = when {
        !flight.opened.isFrom(uri, card) -> Modifier
        item.mediaType == MediaType.ARTIST -> flight.becomesHero(uri, artUrl)
        else -> with(flight) { Modifier.flies(uri) }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return CardCover(modifier) {
        flight.opened.opened(uri, card)
        flight.colorsOf(item)?.let { scope.launch { preloadArtwork(context, it, shown = artUrl) } }
    }
}

/* A card without a picture has nothing that a hero could show. */
@Composable
private fun CoverFlight.becomesHero(page: String, artUrl: String?): Modifier {
    val context = LocalContext.current
    val picture = remember(artUrl) { pictureAtHand(context, artUrl) } ?: return Modifier
    val hero = heroFlight(page, onPage = false)
    return Modifier.onSizeChanged { if (!hero.inFlight) cardWidths[page] = it.width }.then(hero.modifier).heroLook(picture, heroes[page], hero::strengthAt)
}

/* The cover at the top of a page. */
@Composable
internal fun Modifier.pageCover(): Modifier {
    val flight = LocalCoverFlight.current ?: return this
    val page = LocalCoverPage.current ?: return this
    return with(flight) { flies(page) }
}

/* For the hero at the top of a page, whose `look` a card takes over when the picture goes back to it. */
@Composable
internal fun rememberPageHero(look: HeroLook, width: Int): HeroFlight? {
    val flight = LocalCoverFlight.current ?: return null
    val page = LocalCoverPage.current ?: return null
    SideEffect {
        flight.heroes[page] = look
        flight.heroWidths[page] = width
    }
    return flight.heroFlight(page, onPage = true)
}

@Composable
internal fun Modifier.overFlight(): Modifier {
    val flight = LocalCoverFlight.current ?: return this
    val page = LocalCoverPage.current
    return if (page == null || !flight.opened.hasCardOf(page)) this else with(flight) { overFlight() }
}
