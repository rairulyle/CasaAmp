package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.skullpluggery.casaamp.core.playback.ArmPlace
import com.skullpluggery.casaamp.core.theme.NowPlayingLook

/* The artwork on now playing in the look chosen for it: a cover that melts into the backdrop, or a record on a turntable
   that turns while `playing`. `artUrl` is the large image; null draws a placeholder. A `centred` cover stands in the middle
   of the screen and melts away on both sides; either fills the screen with its surroundings, shaded where the text over it
   starts, at `textTop` of the height. A turntable stands in the room it is given as `fit` says, with `names` lettered around
   the record's label, its arm at `arm` and following `progress` (0 to 1) through the track; `drawnHeight` is for a room
   whose height changes, see `Turntable`. */
@Composable
fun NowPlayingArt(
    look: NowPlayingLook,
    artUrl: String?,
    playing: Boolean,
    modifier: Modifier = Modifier,
    centred: Boolean = false,
    fit: TurntableFit = TurntableFit(RunsOff.START),
    arm: ArmPlace = ArmPlace.AT_REST,
    names: List<String> = emptyList(),
    progress: () -> Float = { 0f },
    drawnHeight: (() -> Float)? = null,
    textTop: () -> Float = { TEXT_TOP },
) {
    when (look) {
        NowPlayingLook.COVER -> CoverArt(artUrl = artUrl, centred = centred, textTop = textTop, modifier = modifier)
        NowPlayingLook.VINYL -> Turntable(artUrl, names, playing, arm, progress, fit, modifier, drawnHeight)
    }
}
