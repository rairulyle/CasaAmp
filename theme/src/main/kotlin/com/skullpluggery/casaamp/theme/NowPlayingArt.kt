package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.skullpluggery.casaamp.core.theme.NowPlayingLook

/* The artwork on now playing in the look chosen for it: a cover that melts into the backdrop, or a record
   on a turntable that turns while `playing`. `artUrl` is the large image; null draws a placeholder. A
   `centred` cover stands in the middle of the screen and melts away on both sides; a turntable is the same
   either way, as wide as `TURNTABLE_ASPECT` times its height, with `names` lettered around the record's label and its
   arm following `progress` (0 to 1) through the track. */
@Composable
fun NowPlayingArt(
    look: NowPlayingLook,
    artUrl: String?,
    playing: Boolean,
    modifier: Modifier = Modifier,
    centred: Boolean = false,
    names: List<String> = emptyList(),
    progress: () -> Float = { 0f },
) {
    when (look) {
        NowPlayingLook.DYNAMIC -> CoverArt(artUrl = artUrl, centred = centred, modifier = modifier)
        NowPlayingLook.VINYL -> Turntable(artUrl = artUrl, names = names, playing = playing, progress = progress, modifier = modifier)
    }
}
