package com.skullpluggery.casaamp.ui.tv.nav

import androidx.navigation3.runtime.NavKey

/* The back stack after opening `destination`. A page stands in it once: opening it again brings it to the top as it was
   left. Two entries of one page would share their saved state, and pages that lead to each other would pile up under Back. */
internal fun List<NavKey>.opening(destination: Destination): List<NavKey> = when (destination) {
    Destination.Home -> listOf(Destination.Home)
    Destination.Search, Destination.Library, Destination.Stats, Destination.Settings -> listOf(Destination.Home, destination)
    Destination.Accounts, Destination.NowPlaying, Destination.Licences, Destination.Gpl, Destination.ApacheLicence, Destination.OtherLicences, Destination.Diagnostics, Destination.ReportProblem, is Destination.Listed, is Destination.Item -> openingOver(destination)
}

/* The same for a section that Back should leave for the page it was opened from. */
internal fun List<NavKey>.openingOver(destination: Destination): List<NavKey> {
    val (same, others) = partition { it.isSamePageAs(destination) }
    return others + (same.lastOrNull() ?: destination)
}

/* The name and the artwork come from wherever the page was opened. */
private fun NavKey.isSamePageAs(other: Destination): Boolean =
    if (this is Destination.Item && other is Destination.Item) {
        mediaType == other.mediaType && itemId == other.itemId && provider == other.provider
    } else {
        this == other
    }
