package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

@StringRes
internal fun labelOf(order: SortOrder): Int = when (order) {
    SortOrder.NEWEST_FIRST -> R.string.sort_newest_release
    SortOrder.NAME_A_TO_Z -> R.string.sort_name_a_to_z
    SortOrder.NAME_Z_TO_A -> R.string.sort_name_z_to_a
    SortOrder.RECENTLY_ADDED -> R.string.sort_recently_added
    SortOrder.MOST_PLAYED -> R.string.sort_most_played
    SortOrder.RECENTLY_PLAYED -> R.string.sort_recently_played
    SortOrder.ARTIST -> R.string.sort_artist
    SortOrder.RANDOM -> R.string.sort_random
}

/* A list's order: a chip naming the current one, which drops the choices under it. */
@Composable
fun SortControl(order: SortOrder, orders: List<SortOrder>, onChoose: (SortOrder) -> Unit, modifier: Modifier = Modifier) {
    val current = stringResource(labelOf(order))
    MenuChip(text = current, description = stringResource(R.string.sort_by, current), modifier = modifier) { close ->
        SortMenu(order, orders) {
            close()
            onChoose(it)
        }
    }
}

@Composable
private fun SortMenu(order: SortOrder, orders: List<SortOrder>, onChoose: (SortOrder) -> Unit) =
    ChoiceRows(options = orders, current = order, label = { stringResource(labelOf(it)) }, onChoose = onChoose)

@Composable
private fun SortPreview(content: @Composable () -> Unit) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SortChipPreview() = SortPreview { SortControl(SortOrder.NEWEST_FIRST, SortSection.LIBRARY_ALBUMS.options, onChoose = {}) }

@Preview(device = "id:tv_1080p")
@Composable
private fun SortMenuPreview() = SortPreview {
    Column(modifier = Modifier.width(IntrinsicSize.Max)) { SortMenu(SortOrder.NEWEST_FIRST, SortSection.LIBRARY_ALBUMS.options, onChoose = {}) }
}
