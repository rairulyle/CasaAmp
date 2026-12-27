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
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

/* A library holds albums by release and by the day they were added, so there "newest" says which. */
@StringRes
internal fun labelOf(section: SortSection, order: SortOrder): Int = when (order) {
    SortOrder.NEWEST_FIRST -> if (section == SortSection.LIBRARY_ALBUMS) R.string.sort_newest_release else R.string.sort_newest_first
    SortOrder.OLDEST_FIRST -> R.string.sort_oldest_first
    SortOrder.NAME_A_TO_Z -> R.string.sort_name_a_to_z
    SortOrder.NAME_Z_TO_A -> R.string.sort_name_z_to_a
    SortOrder.RECENTLY_ADDED -> R.string.sort_recently_added
    SortOrder.MOST_PLAYED -> R.string.sort_most_played
    SortOrder.RECENTLY_PLAYED -> R.string.sort_recently_played
    SortOrder.ARTIST -> R.string.sort_artist
    SortOrder.MOST_POPULAR -> R.string.sort_most_popular
    SortOrder.RANDOM -> R.string.sort_random
}

/* A list's order: a chip naming the current one, which drops the choices under it. */
@Composable
fun SortControl(sort: SortChoice, onChoose: (SortOrder) -> Unit, modifier: Modifier = Modifier) {
    val current = stringResource(labelOf(sort.section, sort.order))
    MenuChip(text = current, description = stringResource(R.string.sort_by, current), modifier = modifier) { close ->
        SortMenu(sort) {
            close()
            onChoose(it)
        }
    }
}

@Composable
private fun SortMenu(sort: SortChoice, onChoose: (SortOrder) -> Unit) =
    ChoiceRows(options = sort.options, current = sort.order, label = { stringResource(labelOf(sort.section, it)) }, onChoose = onChoose)

@Composable
private fun SortPreview(content: @Composable () -> Unit) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SortChipPreview() = SortPreview { SortControl(SortChoice(SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST), onChoose = {}) }

@Preview(device = "id:tv_1080p")
@Composable
private fun SortMenuPreview() = SortPreview {
    Column(modifier = Modifier.width(IntrinsicSize.Max)) { SortMenu(SortChoice(SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST), onChoose = {}) }
}
