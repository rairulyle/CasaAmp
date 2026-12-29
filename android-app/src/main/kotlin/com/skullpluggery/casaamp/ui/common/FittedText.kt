package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaType

@Immutable
class TextFit(val style: TextStyle, val lines: Int)

/* A longer name steps down in size before it is cut; the smaller sizes take about the height of the larger one's lines. */
val HeroNameFits = listOf(TextFit(CasaType.hero, lines = 2), TextFit(CasaType.screenTitle.copy(lineHeight = 32.sp), lines = 3))
private val smallTrackTitle = CasaType.trackTitle.copy(fontSize = 24.sp, lineHeight = 28.sp)
val TrackTitleFits = listOf(TextFit(CasaType.trackTitle, lines = 2), TextFit(smallTrackTitle, lines = 3))
val TrackTitleFitsOneLine = listOf(TextFit(CasaType.trackTitle, lines = 1), TextFit(smallTrackTitle, lines = 1))
val TrackTitleFitsSmall = TrackTitleFitsOneLine.takeLast(1)
val TrackTitleFitsLeast = listOf(TextFit(CasaType.trackTitle.copy(fontSize = 20.sp, lineHeight = 24.sp), lines = 1))

/* The text in the first of `fits` that holds it whole, or cut short in the last. */
@Composable
fun FittedText(text: String, fits: List<TextFit>, color: Color, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start) {
    Layout(
        modifier = modifier,
        content = {
            fits.forEach { fit ->
                Text(
                    text = text,
                    style = fit.style,
                    color = color,
                    textAlign = textAlign,
                    maxLines = if (fit === fits.last()) fit.lines else fit.lines + 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val index = fits.indices.first { i ->
            i == fits.lastIndex || measurables[i].minIntrinsicHeight(loose.maxWidth) < (fits[i].style.lineHeight * (fits[i].lines + 0.5f)).toPx()
        }
        val chosen = measurables[index].measure(loose)
        layout(chosen.width, chosen.height) { chosen.place(0, 0) }
    }
}
