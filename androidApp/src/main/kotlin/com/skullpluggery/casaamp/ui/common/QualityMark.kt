package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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

/* The server's provider names, read once per connection, for the quality shown in lists and the hero. */
val LocalProviderNames = compositionLocalOf { ProviderNames.NONE }

/* A quality line: the badge for its tier, then its format and where it comes from. */
@Composable
fun QualityMark(
    line: QualityLine,
    modifier: Modifier = Modifier,
    style: TextStyle = CasaType.caption,
    color: Color = CasaTheme.colors.textSecondary,
) {
    val strings = rememberStrings()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        line.tier?.let { QualityBadge(tier = it, label = stringResource(tierLabel(it))) }
        Text(text = qualityLineText(line, strings), style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
