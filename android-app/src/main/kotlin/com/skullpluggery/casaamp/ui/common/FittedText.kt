package com.skullpluggery.casaamp.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import kotlin.math.roundToInt

@Immutable
class TextFit(val style: TextStyle, val lines: Int)

/* A longer name steps down in size before it is cut; the smaller sizes take about the height of the larger one's lines. */
val HeroNameFits = listOf(TextFit(CasaType.hero, lines = 2), TextFit(CasaType.screenTitle.copy(lineHeight = 32.sp), lines = 3))
private val smallTrackTitle = CasaType.trackTitle.copy(fontSize = 24.sp, lineHeight = 28.sp)
val TrackTitleFits = listOf(TextFit(CasaType.trackTitle, lines = 2), TextFit(smallTrackTitle, lines = 3))
val TrackTitleFitsOneLine = listOf(TextFit(CasaType.trackTitle, lines = 1), TextFit(smallTrackTitle, lines = 1))
val TrackTitleFitsSmall = TrackTitleFitsOneLine.takeLast(1)
val TrackTitleFitsLeast = listOf(TextFit(CasaType.trackTitle.copy(fontSize = 20.sp, lineHeight = 24.sp), lines = 1))

/* The text in the first of `fits` that holds it whole, or cut short in the last. The mark of an explicit item stands after its
   last word, or where it is cut. */
@Composable
fun FittedText(text: String, fits: List<TextFit>, color: Color, modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Start, explicit: Boolean = false) {
    /* Written while measuring and read right after. */
    val laidOut = remember(fits) { arrayOfNulls<TextLayoutResult>(fits.size) }
    Layout(
        modifier = modifier,
        content = {
            fits.forEachIndexed { index, fit ->
                Text(
                    text = text,
                    style = fit.style,
                    color = color,
                    textAlign = textAlign,
                    maxLines = if (fit === fits.last()) fit.lines else fit.lines + 1,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { laidOut[index] = it },
                )
            }
            if (explicit) ExplicitMark()
        },
    ) { measurables, constraints ->
        val whole = constraints.copy(minWidth = 0, minHeight = 0)
        val mark = measurables.getOrNull(fits.size)?.measure(whole)
        val markRoom = mark?.let { it.width + CasaSpace.small.roundToPx() } ?: 0
        val loose = if (constraints.hasBoundedWidth) whole.copy(maxWidth = (whole.maxWidth - markRoom).coerceAtLeast(0)) else whole
        val index = fits.indices.first { i ->
            i == fits.lastIndex || measurables[i].minIntrinsicHeight(loose.maxWidth) < (fits[i].style.lineHeight * (fits[i].lines + 0.5f)).toPx()
        }
        val chosen = measurables[index].measure(loose)
        val words = laidOut[index]
        val line = words?.let { it.lineCount - 1 } ?: 0
        val markStart = (words?.getLineRight(line)?.roundToInt() ?: chosen.width) + markRoom - (mark?.width ?: 0)
        layout(maxOf(chosen.width, if (mark == null) 0 else markStart + mark.width), chosen.height) {
            chosen.place(0, 0)
            mark?.place(markStart, ((words?.run { getLineTop(line) + getLineBottom(line) } ?: chosen.height.toFloat()) / 2 - mark.height / 2f).roundToInt())
        }
    }
}
