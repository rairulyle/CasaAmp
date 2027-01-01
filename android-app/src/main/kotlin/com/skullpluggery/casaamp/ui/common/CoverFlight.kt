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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.HeroLook
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.heroLook
import com.skullpluggery.casaamp.theme.pictureAtHand
import kotlin.random.Random

/* The card each page was opened from, by the page's uri. One item can stand on a screen more than once, and two covers
   with one key would fight for the flight. */
@Stable
internal class OpenedCards {
    private val cards = mutableStateMapOf<String, Long>()

    fun opened(page: String, card: Long) {
        cards[page] = card
    }

    fun isFrom(page: String, card: Long): Boolean = cards[page] == card
}

/* One flight between a card and a page with a hero, as either of them sees it. `strength` is how much of the hero's look the picture has:
   the one that is drawn on the way is always the one it goes to, and that starts out as the other. Null while nothing flies. */
@Stable
internal class HeroFlight(val modifier: Modifier, private val flying: () -> Boolean, private val look: State<Float>) {
    val inFlight: Boolean get() = flying()
    val strength: Float? get() = if (flying()) look.value else null
}

@Stable
internal class CoverFlight(private val shared: SharedTransitionScope, val opened: OpenedCards, private val flies: () -> Boolean) {
    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = flies()
    }

    /* By the uri of their page, for the cards that take their pictures back. */
    val heroes = mutableStateMapOf<String, HeroLook>()

    @Composable
    fun heroFlight(page: String, onPage: Boolean): HeroFlight = with(shared) {
        val scope = LocalNavAnimatedContentScope.current
        val state = rememberSharedContentState(page, config)
        val look = scope.transition.animateFloat(
            transitionSpec = { if (targetState == EnterExitState.Visible == onPage) CasaMotion.coverBecomesHero else CasaMotion.heroBecomesCover },
            label = "heroLook",
        ) { if (it == EnterExitState.Visible == onPage) 1f else 0f }
        remember(state, scope, look) {
            HeroFlight(Modifier.sharedElement(state, scope, boundsTransform = coverBounds), { flies() && state.isMatchFound && scope.transition.run { currentState != targetState } }, look)
        }
    }

    /* Stands over the picture that flies, and fades with its page. */
    @Composable
    fun Modifier.overFlight(): Modifier = with(shared) {
        with(LocalNavAnimatedContentScope.current) { renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f).animateEnterExit(fadeIn(CasaMotion.pageFades), fadeOut(CasaMotion.pageFades)) }
    }

    @Composable
    fun Modifier.flies(page: String): Modifier = with(shared) {
        sharedElement(rememberSharedContentState(page, config), LocalNavAnimatedContentScope.current, boundsTransform = coverBounds)
    }
}

private val coverBounds = BoundsTransform { from, to -> if (to.width < from.width) CasaMotion.coverReturns else CasaMotion.coverGrows }

private val LocalCoverFlight = staticCompositionLocalOf<CoverFlight?> { null }

/* The uri of the page this is on, while that page has a cover for one to grow into. */
internal val LocalCoverPage = staticCompositionLocalOf<String?> { null }

/* `flies` says whether covers may: not while a finger carries the page they are on. Without motion they stay where they are. */
@Composable
internal fun CoverFlights(flies: () -> Boolean, pages: @Composable () -> Unit) {
    val opened = remember { OpenedCards() }
    val may by rememberUpdatedState(flies)
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    SharedTransitionLayout {
        val flight = remember(this) { CoverFlight(this, opened) { motion && may() } }
        CompositionLocalProvider(LocalCoverFlight provides flight, content = pages)
    }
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
    return CardCover(modifier) { flight.opened.opened(uri, card) }
}

/* A card without a picture has nothing that a hero could show. */
@Composable
private fun CoverFlight.becomesHero(page: String, artUrl: String?): Modifier {
    val context = LocalContext.current
    val picture = remember(artUrl) { pictureAtHand(context, artUrl) } ?: return Modifier
    val hero = heroFlight(page, onPage = false)
    return hero.modifier.heroLook(picture, heroes[page]) { hero.strength }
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
internal fun rememberPageHero(look: HeroLook): HeroFlight? {
    val flight = LocalCoverFlight.current ?: return null
    val page = LocalCoverPage.current ?: return null
    SideEffect { flight.heroes[page] = look }
    return flight.heroFlight(page, onPage = true)
}

@Composable
internal fun Modifier.overFlight(): Modifier {
    val flight = LocalCoverFlight.current ?: return this
    return with(flight) { overFlight() }
}
