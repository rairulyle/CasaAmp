package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.ArmDrag

/* The turntable's arm as another handle of the progress bar: both hold the same `scrub`, so the bar and the time follow the
   arm, and the music goes there once, when it is let go. */
internal class ArmSeek(override val seconds: Int, private val scrub: Scrub, private val onSeek: (seconds: Int) -> Unit) : ArmDrag {
    override fun hold(progress: Float) = scrub.hold(progress.toDouble())

    override fun letGo() {
        scrub.letGo()?.let { onSeek(secondsAt(it, seconds)) }
    }

    override fun drop() = scrub.drop()
}

/* What the arm can seek in: null for a radio station, without a length, and where the speaker cannot. */
internal fun NowPlaying.soughtSeconds(): Int? = duration?.takeIf { seekable }

@Composable
internal fun rememberArmSeek(track: NowPlaying, scrub: Scrub, onSeek: (seconds: Int) -> Unit): ArmDrag? {
    val seek = rememberUpdatedState(onSeek)
    val seconds = track.soughtSeconds()
    return remember(seconds, scrub) { seconds?.let { ArmSeek(it, scrub) { to -> seek.value(to) } } }
}
