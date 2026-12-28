package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.library.ItemQualities
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadge
import com.skullpluggery.casaamp.theme.QualityIcon
import kotlinx.coroutines.flow.map

/* The server's provider names, for the source a release is listed at. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

val LocalItemQualities = staticCompositionLocalOf<ItemQualities?> { null }

/* What is known at once, then what is found out while it is shown. `plays` is for the row of what plays now. */
@Composable
fun qualityOf(item: MediaItem?, plays: Boolean = false): QualityLine? {
    val qualities = LocalItemQualities.current ?: return null
    val line = remember(qualities, item, plays) { mutableStateOf(item?.let { qualities.now(it, plays) }) }
    LaunchedEffect(line) { item?.let { shown -> qualities.of(shown, plays).collect { line.value = it } } }
    return line.value
}

/* Looks up the qualities of the tracks near the view before one of them takes focus. `keyOf` gives the list's key for
   the item at a place. */
@Composable
fun QualitiesNearView(items: List<MediaItem?>, keyOf: (Int) -> Any, visibleKeys: () -> List<Any>) {
    val qualities = LocalItemQualities.current ?: return
    LaunchedEffect(qualities, items) {
        val places = items.indices.associateBy(keyOf)
        val inView = snapshotFlow { visibleKeys().mapNotNull(places::get) }
        qualities.follow(items, inView.map { if (it.isEmpty()) IntRange.EMPTY else it.first()..it.last() })
    }
}

@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
    form: FormatLevel = FormatLevel.FULL,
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
        line.source?.let { SourceIcon(it, sourceIconSize(style), color) }
    }
}

/* A row shows its quality only under focus, so a list stays calm. */
fun rowQualityShown(line: QualityLine?, focused: Boolean): Boolean = line != null && focused

/* The fullest form of the mark that fits the width it is given, down to the tier's glyph; where not even that fits, nothing. */
@Composable
fun FittedQualityMark(line: QualityLine, style: TextStyle, from: FormatLevel = FormatLevel.FULL) {
    val forms = qualityForms(line, from)
    val content: @Composable () -> Unit = {
        forms.forEach { QualityMark(line, style = style, form = it) }
        line.tier?.let { tier ->
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                QualityIcon(tier = tier, label = stringResource(tierLabel(tier)))
                line.source?.let { SourceIcon(it, sourceIconSize(style), CasaTheme.colors.textSecondary) }
            }
        }
    }
    Layout(content) { measurables, constraints ->
        val natural = measurables.map { it.measure(Constraints(maxHeight = constraints.maxHeight)) }
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val chosen = chooseForm(natural.map { it.width }, free = room, room = room)?.let(natural::get)
        layout(chosen?.width ?: 0, chosen?.height ?: 0) { chosen?.place(0, 0) }
    }
}

/*
 * A list row's title and details with, under focus, the row's quality centred at their right. Neither line moves when
 * focus comes: a line that reaches the quality is only cut shorter, and a title too long for its room scrolls once. The
 * quality takes the fullest form that fits beside both lines; where none does, the shortest. `compact`, for a narrow
 * list, shows the tier's glyph alone. `mark` stands before the details.
 */
@Composable
fun RowText(
    line: QualityLine?,
    focused: Boolean,
    title: String,
    details: String,
    modifier: Modifier = Modifier,
    titleColor: Color = CasaTheme.colors.text,
    detailsColor: Color = CasaTheme.colors.textSecondary,
    compact: Boolean = false,
    mark: (@Composable () -> Unit)? = null,
) {
    val marquee = rememberMarqueeGroup(round = title.takeIf { focused })
    val gap = with(LocalDensity.current) { CasaSpace.medium.roundToPx() }
    Layout(
        modifier = modifier,
        content = {
            Column {
                MarqueeText(text = title, style = CasaType.body, group = marquee, color = titleColor)
                val line: @Composable () -> Unit = {
                    if (details.isNotEmpty()) Text(text = details, style = CasaType.caption, color = detailsColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (mark == null) {
                    line()
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
                        mark()
                        line()
                    }
                }
            }
            line?.takeIf { rowQualityShown(it, focused) }?.let { shown ->
                if (compact) {
                    shown.tier?.let { QualityIcon(tier = it, label = stringResource(tierLabel(it))) }
                } else {
                    qualityForms(shown, FormatLevel.SHORT).forEach { QualityMark(shown, form = it) }
                }
            }
        },
    ) { measurables, constraints ->
        val natural = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val marks = measurables.drop(1).map { it.measure(Constraints()) }
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else natural
        val mark = chooseForm(marks.map { it.width }, free = width - natural - gap, room = width)?.let(marks::get)
        val lines = measurables[0].measure(Constraints(maxWidth = (width - (mark?.let { it.width + gap } ?: 0)).coerceAtLeast(0)))
        val height = maxOf(lines.height, constraints.minHeight)
        layout(width, height) {
            lines.place(0, (height - lines.height) / 2)
            mark?.place(width - mark.width, (height - mark.height) / 2)
        }
    }
}
