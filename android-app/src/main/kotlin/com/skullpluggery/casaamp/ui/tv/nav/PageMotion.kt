package com.skullpluggery.casaamp.ui.tv.nav

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavKey
import com.skullpluggery.casaamp.theme.CasaMotion
import kotlin.math.roundToInt

internal val sections = listOf(Destination.Home, Destination.Search, Destination.Library, Destination.Stats, Destination.Settings)

/* An entry leaving with the pop transition is no longer on the back stack, so the section is remembered from when it opened. */
internal fun List<NavKey>.sectionOf(destination: Destination): Destination {
    val stack = filterIsInstance<Destination>()
    return stack.take(stack.indexOf(destination) + 1).lastOrNull { it in sections } ?: Destination.Home
}

internal enum class PageWay { Forward, Back }

/* Between sections a page comes from the side its section is on in the bar, whatever the back stack does; within one,
   deeper pages come from the end. */
internal fun pageWay(from: Destination, to: Destination, goesBack: Boolean): PageWay {
    val ahead = sections.indexOf(to) - sections.indexOf(from)
    return if (ahead < 0 || (ahead == 0 && goesBack)) PageWay.Back else PageWay.Forward
}

internal enum class PageChange { Slide, Flight, Carried, Fade }

/* A page a finger carried is on its way already, and the page under it was there to be seen: moved aside, its edge would show
   for as long as the finger holds the other. Where a cover flies between two pages it is all that moves. */
internal fun pageChange(motion: Boolean, byFinger: Boolean, flies: Boolean = false): PageChange = when {
    !motion -> PageChange.Fade
    flies -> PageChange.Flight
    byFinger -> PageChange.Carried
    else -> PageChange.Slide
}

/* `width` is that of the page, for a part of it that is narrower. */
internal fun PageChange.transform(way: PageWay, width: Int? = null): ContentTransform {
    val side = if (way == PageWay.Forward) CasaMotion.PAGE_TRAVEL else -CasaMotion.PAGE_TRAVEL
    val comes = slideInHorizontally(CasaMotion.pageSlides) { ((width ?: it) * side).roundToInt() }
    val goes = slideOutHorizontally(CasaMotion.pageSlides) { -((width ?: it) * side).roundToInt() } + fadeOut(CasaMotion.pageFades)
    return when (this) {
        PageChange.Slide -> comes + fadeIn(CasaMotion.pageFades) togetherWith goes
        PageChange.Flight -> fadeIn(CasaMotion.flightFills) togetherWith fadeOut(CasaMotion.flightClears)
        PageChange.Carried -> EnterTransition.None togetherWith goes
        /* The screens share one background, so the outgoing one would show through the incoming one's empty areas: it
           leaves quickly while the incoming one eases in. */
        PageChange.Fade -> fadeIn(CasaMotion.pageOnlyComes) togetherWith fadeOut(CasaMotion.pageOnlyGoes)
    }
}
