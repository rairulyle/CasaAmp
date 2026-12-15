package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

@Composable
fun ScreenMessage(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(
        modifier = modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.large),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
    ) {
        Text(text = text, style = CasaType.rowTitle, color = CasaColors.textSecondary)
        action()
    }
}
