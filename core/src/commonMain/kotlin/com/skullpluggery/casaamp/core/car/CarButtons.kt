package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.playback.NowPlaying

/* What a car's player has beside play, pause and the steps, the most used first. */
sealed interface CarButton {
    data object SkipBack : CarButton
    data object SkipForward : CarButton
    data class Like(val liked: Boolean) : CarButton
    data class Shuffle(val on: Boolean) : CarButton
    data class Repeat(val mode: RepeatMode) : CarButton
}

/* The notification and the lock screen show these too: outside a car they get the like alone. */
fun sessionButtonsOf(inCar: Boolean, now: NowPlaying?, like: PlayingLike?, known: KnownLikes): List<CarButton> =
    carButtonsOf(now, like, known).filter { inCar || it is CarButton.Like }

/* Without the like of a radio song whose track is not known yet: the button would not say what it likes. */
fun carButtonsOf(now: NowPlaying?, like: PlayingLike?, known: KnownLikes): List<CarButton> {
    if (now == null || !now.hasTrack) return emptyList()
    val skips = if (now.skipsSeconds) listOf(CarButton.SkipBack, CarButton.SkipForward) else emptyList()
    val likes = listOfNotNull(like?.takeIf { it.speakerId == now.speakerId }?.item?.let { CarButton.Like(known.isLiked(it)) })
    val order = if (now.canReorder) listOf(CarButton.Shuffle(now.shuffle), CarButton.Repeat(now.repeat)) else emptyList()
    return skips + likes + order
}
