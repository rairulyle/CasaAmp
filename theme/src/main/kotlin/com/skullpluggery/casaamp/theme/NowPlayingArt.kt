package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.skullpluggery.casaamp.core.theme.NowPlayingStyle

/* The artwork on now playing as the theme presents it: a cover that melts into the backdrop, or a record
   that turns while `playing`. `artUrl` is the large image; null draws a placeholder. A `centred` cover
   stands in the middle of the screen and melts away on both sides; a record is the same either way. */
@Composable
fun NowPlayingArt(artUrl: String?, playing: Boolean, modifier: Modifier = Modifier, centred: Boolean = false) {
    when (CasaTheme.spec.nowPlaying) {
        NowPlayingStyle.COVER -> CoverArt(artUrl = artUrl, centred = centred, modifier = modifier)
        NowPlayingStyle.VINYL -> VinylRecord(artUrl = artUrl, spinning = playing, modifier = modifier)
    }
}
