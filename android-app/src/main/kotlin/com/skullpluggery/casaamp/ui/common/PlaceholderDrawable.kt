package com.skullpluggery.casaamp.ui.common

import androidx.annotation.DrawableRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.Placeholder

/* Its icon for what is drawn by another app: the car and the home screen. */
val Placeholder.drawable: Int
    @DrawableRes get() = when (this) {
        Placeholder.ARTIST -> R.drawable.ic_missing_artist
        Placeholder.ALBUM -> R.drawable.ic_missing_album
        Placeholder.MUSIC -> R.drawable.ic_missing_music
        Placeholder.PLAYLIST -> R.drawable.ic_missing_playlist
        Placeholder.RADIO -> R.drawable.ic_missing_radio
        Placeholder.AUDIOBOOK -> R.drawable.ic_missing_audiobook
        Placeholder.PODCAST -> R.drawable.ic_missing_podcast
    }
