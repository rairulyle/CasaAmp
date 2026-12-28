package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged

/* Whether a remote is on the lyrics. */
@Stable
class LyricsUse {
    val lines = FocusRequester()
    var focused by mutableStateOf(false)
}

/* `left` and `right` are where focus goes from the lines. */
@Composable
fun LyricsView(
    shown: LyricsShown,
    position: () -> Double,
    duration: Int?,
    controlsShown: State<Boolean>,
    arrangement: LyricsArrangement,
    use: LyricsUse,
    focusable: Boolean,
    left: FocusRequester,
    right: FocusRequester,
    onSeek: ((seconds: Int) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    /* Lyrics that go while they have focus do not tell that it is gone. */
    DisposableEffect(use) { onDispose { use.focused = false } }
    Box(modifier = modifier.onFocusChanged { use.focused = it.hasFocus }) {
        LyricsPane(
            lyrics = shown.lyrics,
            position = position,
            duration = duration,
            controlsShown = controlsShown,
            arrangement = arrangement,
            modifier = Modifier.fillMaxSize().focusProperties {
                this.left = left
                this.right = right
            },
            use = use,
            focusable = focusable,
            onSeek = onSeek,
        )
    }
}
