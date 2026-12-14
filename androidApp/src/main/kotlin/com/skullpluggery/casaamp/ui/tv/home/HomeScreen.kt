package com.skullpluggery.casaamp.ui.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType

@Composable
fun HomeScreen() {
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = stringResource(R.string.home_title), style = CasaType.screenTitle, color = CasaColors.text)
        Text(text = stringResource(R.string.home_empty), style = CasaType.body, color = CasaColors.textSecondary)
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun HomePreview() {
    CasaAmpTheme {
        Column(modifier = Modifier.fillMaxSize().background(CasaColors.background)) { HomeScreen() }
    }
}
