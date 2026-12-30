package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.playedPart
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.tv.nowplaying.rememberPosition
import kotlin.math.roundToInt

internal val PlayedLineHeight = 2.dp

/* Where the music is, to look at only. Nothing for what has no end. */
@Composable
internal fun PlayedLine(track: NowPlaying, position: () -> Double, modifier: Modifier = Modifier) {
    if (track.playedPart(0.0) == null) return
    val colors = CasaTheme.colors
    val elapsed = rememberPosition(position)
    var width by remember { mutableIntStateOf(0) }
    // Whole pixels, so a position tick that moves the line by less than one draws nothing.
    val filled by remember(track, elapsed) { derivedStateOf { ((track.playedPart(elapsed.value) ?: 0.0) * width).roundToInt() } }
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(PlayedLineHeight)
            .onSizeChanged { width = it.width }
            .drawBehind {
                val corner = CornerRadius(size.height / 2)
                drawRoundRect(colors.track, cornerRadius = corner)
                drawRoundRect(colors.text, Offset.Zero, Size(filled.toFloat(), size.height), corner)
            },
    )
}
