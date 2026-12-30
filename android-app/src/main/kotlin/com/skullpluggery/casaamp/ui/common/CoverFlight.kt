package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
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

@Stable
internal class CoverFlight(private val shared: SharedTransitionScope, val opened: OpenedCards, private val flies: () -> Boolean) {
    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = flies()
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
internal fun rememberCardCover(uri: String): CardCover {
    val flight = LocalCoverFlight.current ?: return remember { CardCover(Modifier) {} }
    val card = rememberSaveable { Random.nextLong() }
    val modifier = if (flight.opened.isFrom(uri, card)) with(flight) { Modifier.flies(uri) } else Modifier
    return CardCover(modifier) { flight.opened.opened(uri, card) }
}

/* The cover at the top of a page. */
@Composable
internal fun Modifier.pageCover(): Modifier {
    val flight = LocalCoverFlight.current ?: return this
    val page = LocalCoverPage.current ?: return this
    return with(flight) { flies(page) }
}
