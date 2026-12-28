package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.party.PartyMark
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType

private val labelShape = RoundedCornerShape(4.dp)

@get:StringRes
internal val PartyMark.label: Int
    get() = when (this) {
        PartyMark.GUEST -> R.string.party_guest
        PartyMark.BOOSTED -> R.string.party_boosted
    }

/* No higher than the line of details it stands on, so a row with one looks like any other. */
@Composable
fun PartyLabel(mark: PartyMark) = Text(
    text = stringResource(mark.label),
    style = CasaType.badge,
    color = CasaTheme.colors.textSecondary,
    maxLines = 1,
    modifier = Modifier.border(CasaSpace.hairline, CasaTheme.colors.textTertiary, labelShape).padding(horizontal = CasaSpace.small / 2),
)
