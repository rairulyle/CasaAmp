package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/* The artwork of a page: `small` is the one its colors come from, and `shown` a larger copy of it that a card has just shown. */
class PageArt(val small: String, val shown: String?)

/* On a page that comes and goes with a flight: the color behind the pages changes as far as the flight is, whoever moves it. `there` is
   how much of the way to this page has been gone. The palette of the screen is behind that: it changes once the page has been opened,
   or left. So the page brings its own colors, of its `art`, and while it is `leaving` has those of the page under it come back, `behind`. */
@Composable
fun BackdropRides(there: () -> Float, moving: () -> Boolean, leaving: Boolean, art: PageArt?, behind: String?) {
    val backdrop = LocalBackdrop.current
    val way by rememberUpdatedState(there)
    DisposableEffect(backdrop) {
        val ride = { way().takeIf { moving() } }
        backdrop.ride = ride
        onDispose { if (backdrop.ride === ride) backdrop.ride = { null } }
    }
    val own = rememberArtwork(art?.small, art?.shown)
    val under = rememberArtwork(behind)
    val tones = tonalTones(rememberColors(if (leaving) under else own))
    val known = if (leaving) under !is ArtworkStatus.Loading else own is ArtworkStatus.Loaded
    LaunchedEffect(backdrop, tones, known, leaving) {
        if (known && moving()) backdrop.tones.show(tones, crossfade = true) { (if (leaving) 1f - way() else way()).takeIf { moving() } }
    }
}

/* The colors of a page while pages change: one that `leaves` keeps those it had, and one that `comes` has those of its own artwork
   already, `art`, where the screen still has those of the other page. */
@Composable
fun SteadyColors(leaves: Boolean, comes: Boolean, art: String?, content: @Composable () -> Unit) {
    val now = CasaTheme.colors
    val kept = remember { KeptColors(now) }
    val own = rememberArtwork(art.takeIf { comes })
    val ofArt = rememberColors(own)
    val colors = when {
        leaves -> kept.colors
        comes && own !is ArtworkStatus.Loading -> ofArt
        else -> now
    }
    SideEffect { kept.colors = colors }
    CompositionLocalProvider(LocalCasaColors provides colors, content = content)
}

private class KeptColors(var colors: CasaColors)
