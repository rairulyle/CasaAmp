package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadge
import com.skullpluggery.casaamp.theme.QualityBadgeHeight

/* The server's provider names, read once per connection, for the quality shown in lists and the hero. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

private const val SEPARATOR = "·"

/* A quality line: the badge for its tier, then its format and where it comes from. */
@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
    short: Boolean = false,
) {
    val strings = rememberStrings()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        line.tier?.let { QualityBadge(tier = it, label = stringResource(tierLabel(it))) }
        Text(text = qualityLineText(line, strings, short), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* A row's second line. Under focus it ends with the row's quality, which keeps its room in a narrow row; the line
   is as tall as a badge either way, so the row does not move when the quality appears. */
@Composable
fun DetailsLine(text: String, quality: QualityLine?, color: Color = CasaTheme.colors.textSecondary) {
    Row(
        modifier = Modifier.heightIn(min = QualityBadgeHeight),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text.isNotEmpty()) {
            Text(text = text, style = CasaType.caption, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        quality?.let {
            if (text.isNotEmpty() && it.tier == null) Text(text = SEPARATOR, style = CasaType.caption, color = color)
            QualityMark(it, short = true)
        }
    }
}
