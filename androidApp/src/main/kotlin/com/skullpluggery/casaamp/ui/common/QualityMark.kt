package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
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

/* The server's provider names, read once per connection, for the quality shown in lists and the hero. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
    form: QualityForm = QualityForm(FormatLevel.FULL, withSource = true),
) {
    val strings = rememberStrings()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        line.tier?.let { QualityBadge(tier = it, label = stringResource(tierLabel(it))) }
        val text = qualityFormText(line, form, strings)
        if (text.isNotEmpty()) Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* A row shows its quality only under focus, so a list stays calm. */
fun rowQualityShown(line: QualityLine?, focused: Boolean): Boolean = line != null && focused

/* The fullest form of the mark that fits the width it is given; with none, the shortest cut to that width. */
@Composable
fun FittedQualityMark(line: QualityLine, style: TextStyle, from: FormatLevel = FormatLevel.FULL) {
    val forms = qualityForms(line, from)
    Layout(content = { forms.forEach { QualityMark(line, style = style, form = it) } }) { measurables, constraints ->
        val natural = measurables.map { it.measure(Constraints(maxHeight = constraints.maxHeight)) }
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val chosen = chooseForm(natural.map { it.width }, forms.map { it.withSource }, free = room, room = room)?.let(natural::get)
            ?: measurables.last().measure(constraints.copy(minWidth = 0))
        layout(chosen.width, chosen.height) { chosen.place(0, 0) }
    }
}

/*
 * A list row's title and details with, under focus, the row's quality at the right of the details line, before the
 * duration. The text is laid out the same with focus and without, so neither the text nor the row moves: the title is
 * never covered, and the details line fades out under the quality only where it reaches it. The quality takes the
 * fullest form that fits beside the details; where none does, the shortest that still names the source.
 */
@Composable
fun RowText(
    line: QualityLine?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    details: (@Composable () -> Unit)? = null,
) {
    val shown = rowQualityShown(line, focused)
    val titleCut = remember { mutableIntStateOf(NO_CUT) }
    val detailsCut = remember { mutableIntStateOf(NO_CUT) }
    val fade = with(LocalDensity.current) { CasaSpace.large.toPx() }
    val gap = with(LocalDensity.current) { CasaSpace.medium.roundToPx() }
    val forms = if (shown && line != null) qualityForms(line, FormatLevel.SHORT) else emptyList()
    Layout(
        modifier = modifier,
        content = {
            Box(modifier = Modifier.fadedAt(titleCut, fade, shown && details == null)) { title() }
            Box(modifier = Modifier.fadedAt(detailsCut, fade, shown && details != null)) { details?.invoke() }
            if (line != null) forms.forEach { QualityMark(line, form = it) }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val titleLine = measurables[0].measure(loose)
        val detailsLine = measurables[1].measure(loose)
        val marks = measurables.drop(2).map { it.measure(Constraints()) }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else maxOf(titleLine.width, detailsLine.width)
        val beside = if (details == null) titleLine else detailsLine
        val mark = chooseForm(marks.map { it.width }, forms.map { it.withSource }, width - beside.width - gap, width)?.let(marks::get)
        val height = maxOf(titleLine.height + detailsLine.height, constraints.minHeight)
        layout(width, height) {
            val top = (height - titleLine.height - detailsLine.height) / 2
            titleLine.place(0, top)
            detailsLine.place(0, top + titleLine.height)
            val start = mark?.let { width - it.width }
            val cuts = rowFade(titleLine.width, detailsLine.width.takeIf { details != null }, start, mark?.width ?: 0, gap)
            titleCut.intValue = cuts.title
            detailsCut.intValue = cuts.details
            /* The badge is taller than the details line: it hangs from that line's top, clear of a long title. */
            val markTop = if (beside === detailsLine) top + titleLine.height else top + (titleLine.height - (mark?.height ?: 0)) / 2
            mark?.place(start ?: width, markTop)
        }
    }
}

const val NO_CUT = Int.MAX_VALUE

/* Where a row's lines fade out under its mark. Without a details line the mark sits beside the title, so the title fades. */
data class RowFade(val title: Int = NO_CUT, val details: Int = NO_CUT)

fun rowFade(titleWidth: Int, detailsWidth: Int?, markStart: Int?, markWidth: Int, gap: Int): RowFade {
    val cut = markStart?.takeIf { markWidth > 0 }?.let { (it - gap).coerceAtLeast(0) } ?: return RowFade()
    return if (detailsWidth == null) {
        RowFade(title = cut.takeIf { titleWidth > it } ?: NO_CUT)
    } else {
        RowFade(details = cut.takeIf { detailsWidth > it } ?: NO_CUT)
    }
}

private fun Modifier.fadedAt(cut: MutableIntState, fade: Float, shown: Boolean): Modifier = this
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
    }
