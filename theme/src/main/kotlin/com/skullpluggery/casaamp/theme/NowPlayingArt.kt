package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.skullpluggery.casaamp.core.theme.NowPlayingLook

/* The artwork on now playing in the look chosen for it: a cover that melts into the backdrop, or a record
   on a turntable that turns while `playing`. `artUrl` is the large image; null draws a placeholder. A
   `centred` cover stands in the middle of the screen and melts away on both sides; either fills the screen with its
   surroundings, shaded where the text over it starts, at `textTop` of the height. A turntable
   stands straight on the backdrop in room of any shape, its arm following `progress` (0 to 1) through the track; `centred`
   its record is whole and in the middle, else it runs off to the left where the room is narrow. */
@Composable
fun NowPlayingArt(
    look: NowPlayingLook,
    artUrl: String?,
    playing: Boolean,
    modifier: Modifier = Modifier,
    centred: Boolean = false,
    progress: () -> Float = { 0f },
    textTop: () -> Float = { TEXT_TOP },
) {
    when (look) {
        NowPlayingLook.COVER -> CoverArt(artUrl = artUrl, centred = centred, textTop = textTop, modifier = modifier)
        NowPlayingLook.VINYL -> Turntable(artUrl = artUrl, playing = playing, progress = progress, centred = centred, modifier = modifier)
    }
}
