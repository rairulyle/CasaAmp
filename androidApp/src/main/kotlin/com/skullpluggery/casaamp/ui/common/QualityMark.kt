package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadge

private const val ROW_SHARE = 0.6f

/* The server's provider names, read once per connection, for the quality shown in lists and the hero. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
    short: Boolean = false,
    withFormat: Boolean = true,
) {
    val strings = rememberStrings()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        line.tier?.let { QualityBadge(tier = it, label = stringResource(tierLabel(it))) }
        if (withFormat) {
            val text = qualityLineText(line, strings, short)
            if (text.isNotEmpty()) Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

data class RowForm(val line: QualityLine, val withFormat: Boolean)

/* From the fullest to the shortest: the source name goes first, then the format, leaving the badge. */
fun rowForms(line: QualityLine): List<RowForm> = listOfNotNull(
    RowForm(line, withFormat = true),
    RowForm(line.copy(sourceName = null), withFormat = true).takeIf { line.sourceName != null },
    RowForm(line.copy(sourceName = null), withFormat = false).takeIf { line.tier != null },
)

fun fittingForm(widths: List<Int>, room: Int): Int? = widths.indexOfFirst { it <= room }.takeIf { it >= 0 }

/* The first of `forms` that fits the room it is given, uncut; with none, the last cut to the room, or nothing. */
@Composable
private fun Fitted(forms: List<@Composable () -> Unit>, share: Float, cutLast: Boolean, modifier: Modifier = Modifier) {
    Layout(content = { forms.forEach { it() } }, modifier = modifier) { measurables, constraints ->
        val natural = measurables.map { it.measure(Constraints(maxHeight = constraints.maxHeight)) }
        val room = if (constraints.hasBoundedWidth) (constraints.maxWidth * share).toInt() else Int.MAX_VALUE
        val chosen = fittingForm(natural.map { it.width }, room)?.let(natural::get)
            ?: measurables.last().takeIf { cutLast }?.measure(constraints.copy(minWidth = 0, maxWidth = room))
        layout(chosen?.width ?: 0, chosen?.height ?: 0) { chosen?.place(0, 0) }
    }
}

/*
 * A list row's text with, under focus, the row's quality at its right before the duration. The text is laid out the
 * same with focus and without, so it never moves or reflows: the quality is drawn over the end of the text's room, and
 * where the text reaches it, the text fades out under it. The quality takes at most 60% of the room, giving up its
 * source name, then its format, before any word is cut.
 */
@Composable
fun RowText(line: QualityLine?, shown: Boolean, modifier: Modifier = Modifier, text: @Composable () -> Unit) {
    val cut = remember { mutableIntStateOf(Int.MAX_VALUE) }
    val fade = with(LocalDensity.current) { CasaSpace.large.toPx() }
    val gap = with(LocalDensity.current) { CasaSpace.medium.roundToPx() }
    Layout(
        modifier = modifier,
        content = {
            Box(
                modifier = Modifier
                    .graphicsLayer { compositingStrategy = if (shown) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
                    .drawWithContent {
                        drawContent()
                        val end = cut.intValue.toFloat()
                        if (end < size.width) {
                            drawRect(
                                brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = end - fade, endX = end),
                                blendMode = BlendMode.DstOut,
                            )
                            drawRect(Color.Black, topLeft = Offset(end, 0f), blendMode = BlendMode.DstOut)
                        }
                    },
            ) { text() }
            if (line != null && shown) {
                Fitted(
                    forms = rowForms(line).map { form -> { QualityMark(form.line, short = true, withFormat = form.withFormat) } },
                    share = ROW_SHARE,
                    cutLast = false,
                )
            }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0)
        val textPlaceable = measurables[0].measure(loose)
        val quality = measurables.getOrNull(1)?.measure(loose.copy(minHeight = 0))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else textPlaceable.width
        val height = maxOf(textPlaceable.height, quality?.height ?: 0)
        layout(width, height) {
            textPlaceable.place(0, (height - textPlaceable.height) / 2)
            val start = quality?.takeIf { it.width > 0 }?.let { width - it.width }
            cut.intValue = start?.let { (it - gap).coerceAtLeast(0) }?.takeIf { it < textPlaceable.width } ?: Int.MAX_VALUE
            quality?.place(start ?: width, (height - quality.height) / 2)
        }
    }
}

/* Now playing's quality, which leaves out the source name where the whole line does not fit. */
@Composable
fun FittedQualityMark(line: QualityLine, style: TextStyle) {
    val forms = listOfNotNull(line, line.copy(sourceName = null).takeIf { line.sourceName != null })
    Fitted(forms = forms.map { form -> { QualityMark(form, style = style) } }, share = 1f, cutLast = true)
}
