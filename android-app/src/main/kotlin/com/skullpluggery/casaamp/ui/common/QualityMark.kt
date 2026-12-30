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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.library.ItemQualities
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalConnection
import com.skullpluggery.casaamp.theme.InlineQualityBadge
import com.skullpluggery.casaamp.theme.QualityBadge
import com.skullpluggery.casaamp.theme.QualityIcon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/* The server's provider names, for the source a release is listed at. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

val LocalItemQualities = staticCompositionLocalOf<ItemQualities?> { null }

/* What is known at once, then what is found out while it is shown. */
@Composable
fun qualityOf(item: MediaItem): QualityLine? {
    val qualities = LocalItemQualities.current ?: return null
    return followed(qualities, item, now = { qualities.now(item) }, later = { qualities.of(item) })
}

/* The badge of a row or card in a list, with focus or without; none for what is lossy. What it takes to know it is looked
   up by `QualitiesInView`. `plays` is for the row of what plays now. */
@Composable
fun badgeOf(item: MediaItem?, plays: Boolean = false): QualityTier? {
    val qualities = LocalItemQualities.current ?: return null
    if (item == null) return null
    return followed(qualities, item to plays, now = { qualities.badge(item, plays) }, later = { qualities.badges(item, plays) })
}

/* `item` with its artists, for a list that names it without them. */
@Composable
fun creditedOf(item: MediaItem): MediaItem {
    val qualities = LocalItemQualities.current ?: return item
    return followed(qualities, item, now = { qualities.credited(item) }, later = { qualities.credits(item) }) ?: item
}

@Composable
private fun <T> followed(qualities: ItemQualities, key: Any, now: () -> T?, later: () -> Flow<T?>): T? {
    val shown = remember(qualities, key) { mutableStateOf(now()) }
    LaunchedEffect(shown) { later().collect { shown.value = it } }
    return shown.value
}

/* Every list with badges has one: it looks up the qualities of the items on screen, however they came there. `keyOf` gives
   the list's key for the item at a place. A connection that came back asks again for what was cut off. */
@Composable
fun QualitiesInView(items: List<MediaItem?>, keyOf: (Int) -> Any, visibleKeys: () -> List<Any>) {
    val qualities = LocalItemQualities.current ?: return
    LaunchedEffect(qualities, items, LocalConnection.current) {
        val places = items.indices.associateBy(keyOf)
        val inView = snapshotFlow { visibleKeys().mapNotNull(places::get) }
        qualities.follow(items, inView.map { if (it.isEmpty()) IntRange.EMPTY else it.first()..it.last() })
    }
}

/* The badge at the end of the `words` of a card or row, no higher than they are. None where there are no words: it never
   stands by itself. */
@Composable
internal fun BadgeAfter(words: String, tier: QualityTier?, style: TextStyle) {
    badgeAfter(words, tier)?.let { InlineQualityBadge(tier = it, label = stringResource(tierLabel(it)), text = style) }
}

internal fun badgeAfter(words: String, tier: QualityTier?): QualityTier? = tier.takeIf { words.isNotBlank() }

@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
    form: MarkForm = MarkForm(FormatLevel.FULL),
) {
    val strings = rememberStrings()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        line.tier?.let {
            val label = stringResource(tierLabel(it))
            if (form.badgeWord) QualityBadge(tier = it, label = label) else QualityIcon(tier = it, label = label)
        }
        val text = qualityFormText(line, form.format, strings)
        if (text.isNotEmpty()) Text(text = text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        line.source?.let { SourceIcon(it, sourceIconSize(style), color) }
    }
}

/* The fullest form of the mark that fits the width it is given, down to the tier's glyph; where not even that fits, nothing. */
@Composable
fun FittedQualityMark(line: QualityLine, style: TextStyle, from: FormatLevel = FormatLevel.FULL) {
    val forms = markForms(line, from)
    Layout({ forms.forEach { QualityMark(line, style = style, form = it) } }) { measurables, constraints ->
        val natural = measurables.map { it.measure(Constraints(maxHeight = constraints.maxHeight)) }
        val room = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val chosen = chooseForm(natural.map { it.width }, free = room, room = room)?.let(natural::get)
        layout(chosen?.width ?: 0, chosen?.height ?: 0) { chosen?.place(0, 0) }
    }
}

/* A list row's title and details, with its badge at the end of the details, or of the title where there are none. The words
   are cut shorter to leave it its room, and under focus a title too long for that scrolls once. The mark of an `explicit` item
   stands after the title, `mark` before the details. */
@Composable
fun RowText(
    tier: QualityTier?,
    focused: Boolean,
    title: String,
    details: String,
    modifier: Modifier = Modifier,
    titleColor: Color = CasaTheme.colors.text,
    detailsColor: Color = CasaTheme.colors.textSecondary,
    explicit: Boolean = false,
    mark: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
            MarqueeText(
                text = title,
                style = CasaType.body,
                group = rememberMarqueeGroup(round = title.takeIf { focused }),
                color = titleColor,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (explicit) ExplicitMark()
            if (details.isEmpty()) BadgeAfter(title, tier, CasaType.body)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small), verticalAlignment = Alignment.CenterVertically) {
            mark?.invoke()
            if (details.isNotEmpty()) Text(text = details, style = CasaType.caption, color = detailsColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            BadgeAfter(details, tier, CasaType.caption)
        }
    }
}
