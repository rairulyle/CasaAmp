package com.skullpluggery.casaamp.core.playback

/* Whether the screen is kept from its screensaver and from going off. A screen held in the hand saves its battery instead. */
fun keepsScreenOn(track: NowPlaying?, nowPlayingInFront: Boolean, television: Boolean): Boolean =
    television && nowPlayingInFront && track?.isHeard == true
