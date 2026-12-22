package com.skullpluggery.casaamp.ui.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.skeletonOverflow
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.LocalContentScroll
import com.skullpluggery.casaamp.ui.common.drawnWithAlpha
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.frame.HeroText
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.LocalHero
import com.skullpluggery.casaamp.ui.tv.frame.heroTextHeight

private const val SKELETON_SHELVES = 3
private val shelfSpacing = CasaSpace.small

private val HomeRow.key get() = "$provider/$itemId"

private fun shelfType(index: Int, shelf: HomeShelf) = when {
    index == 0 -> "first"
    shelf.items is Loadable.Ready -> "shelf"
    else -> "skeleton"
}

@Composable
fun HomeScreen(rows: Loadable<List<HomeShelf>>, baseUrl: String, onItem: (MediaItem) -> Unit, onRetry: () -> Unit) {
    when (rows) {
        Loadable.Loading -> Column(
            modifier = Modifier.bleedToEnd(CasaSpace.edgeHorizontal).fillMaxSize().skeletonOverflow(),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            repeat(SKELETON_SHELVES) { SkeletonShelf(title = null) }
        }
        Loadable.Failed -> ScreenMessage(stringResource(R.string.home_failed)) {
            CasaPill(text = stringResource(R.string.action_retry), onClick = onRetry)
        }
        is Loadable.Ready ->
            if (rows.value.isEmpty()) ScreenMessage(stringResource(R.string.home_empty)) else Shelves(rows.value, baseUrl, onItem)
    }
}

@Composable
private fun Shelves(shelves: List<HomeShelf>, baseUrl: String, onItem: (MediaItem) -> Unit) {
    val memory = rememberFocusMemory()
    val restoreKey = memory.savedKey { key -> shelves.any { it.row.key == key && it.items is Loadable.Ready } }
    val state = rememberLazyListState()
    val shelfHeight by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.size ?: 0 } }
    val hero = LocalHero.current
    val scroll = LocalContentScroll.current
    val heroHeight = heroTextHeight(LocalFrame.current.barHeight) - ScrollRoom
    val heroPx = with(LocalDensity.current) { heroHeight.roundToPx() }
    ReportScroll(state, leadExtent = { heroPx })
    AlignedScrolling(state) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(CasaSpace.edgeHorizontal)
                .fillMaxSize()
                .scrollEdges(shelfSpacing, state::bottomCut)
                .remembersFocus(memory, restoreKey.takeUnless { entersFirstRow() }),
            contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(with(LocalDensity.current) { shelfHeight.toDp() })),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            /* The hero's name heads the first shelf's item, so focus coming back to that shelf brings the name
               back too: the list aligns whole items, and an item of its own, holding nothing focusable, would
               stay scrolled away. */
            itemsIndexed(shelves, key = { _, shelf -> shelf.row.key }, contentType = { index, shelf -> shelfType(index, shelf) }) { index, shelf ->
                Column {
                    if (index == 0) HeroText(hero = hero(), height = heroHeight, modifier = Modifier.drawnWithAlpha { scroll?.target?.firstItemShown ?: 1f })
                    Shelf(
                        row = shelf.row,
                        items = shelf.items,
                        baseUrl = baseUrl,
                        onItem = { item ->
                            memory.opened(shelf.row.key)
                            onItem(item)
                        },
                        modifier = memory.child(shelf.row.key, restoreKey),
                    )
                }
            }
        }
    }
}

@Composable
private fun Shelf(row: HomeRow, items: Loadable<List<MediaItem>>, baseUrl: String, onItem: (MediaItem) -> Unit, modifier: Modifier) {
    if (items is Loadable.Ready) {
        MediaShelf(title = row.name, items = items.value, baseUrl = baseUrl, onItem = onItem, modifier = modifier)
    } else {
        SkeletonShelf(title = row.name, modifier = modifier)
    }
}

private val previewRows = listOf("Recently played", "Recently added albums", "Random artists").map {
    HomeRow(itemId = it, provider = "recommendations", name = it, subtitle = null, enabledByDefault = true)
}

@Composable
private fun HomePreview(rows: Loadable<List<HomeShelf>>) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            HomeScreen(rows = rows, baseUrl = "", onItem = {}, onRetry = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun HomeReadyPreview() = HomePreview(
    Loadable.Ready(
        listOf(
            HomeShelf(previewRows[0], Loadable.Ready(previewShelfItems)),
            HomeShelf(previewRows[1], Loadable.Loading),
            HomeShelf(previewRows[2], Loadable.Ready(previewShelfItems.reversed())),
        ),
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun HomeLoadingPreview() = HomePreview(Loadable.Loading)

@Preview(device = "id:tv_1080p")
@Composable
private fun HomeFailedPreview() = HomePreview(Loadable.Failed)

@Preview(device = "id:tv_1080p")
@Composable
private fun HomeEmptyPreview() = HomePreview(Loadable.Ready(emptyList()))
