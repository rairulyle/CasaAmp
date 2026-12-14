package com.skullpluggery.casaamp.ui.tv.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.mediaShelfCardTop
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.tv.frame.LocalClaimContentFocus

private const val SKELETON_SHELVES = 3
private val shelfSpacing = CasaSpace.small

private val HomeRow.key get() = "$provider/$itemId"

/* Keeps the focused shelf's cards at the same height on screen, its title just above them. */
@OptIn(ExperimentalFoundationApi::class)
private class ShelfPivotSpec(private val pivot: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - pivot
}

/* The frame keeps content clear of the screen's right edge; shelves run on to it, so a row reads as continuing. */
private fun Modifier.bleedToEnd(bleed: Dp) = layout { measurable, constraints ->
    val extra = bleed.roundToPx()
    val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(0, 0) }
}

@Composable
fun HomeScreen(rows: Loadable<List<HomeShelf>>, baseUrl: String, onItem: (MediaItem) -> Unit, onRetry: () -> Unit) {
    ClaimFocusOnceFocusable(
        focusable = rows == Loadable.Failed || (rows as? Loadable.Ready)?.value?.any { it.items is Loadable.Ready } == true,
    )
    when (rows) {
        Loadable.Loading -> Column(
            modifier = Modifier.bleedToEnd(CasaSpace.edgeHorizontal).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            repeat(SKELETON_SHELVES) { SkeletonShelf(title = null) }
        }
        Loadable.Failed -> Message(stringResource(R.string.home_failed)) {
            CasaPill(text = stringResource(R.string.home_retry), onClick = onRetry)
        }
        is Loadable.Ready ->
            if (rows.value.isEmpty()) Message(stringResource(R.string.home_empty)) else Shelves(rows.value, baseUrl, onItem)
    }
}

@Composable
private fun ClaimFocusOnceFocusable(focusable: Boolean) {
    val claim = LocalClaimContentFocus.current
    var claimed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(focusable) {
        if (!focusable || claimed) return@LaunchedEffect
        withFrameNanos {}
        claim()
        claimed = true
    }
}

private class FocusedShelf(var key: String? = null)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelves(shelves: List<HomeShelf>, baseUrl: String, onItem: (MediaItem) -> Unit) {
    /* As in a shelf, the focused shelf is noted without state and becomes the restore target only when
       focus leaves the column or a card is opened, so moving up and down recomposes nothing. */
    var lastShelf by rememberSaveable { mutableStateOf<String?>(null) }
    val focused = remember { FocusedShelf() }
    val lastShelfFocus = remember { FocusRequester() }
    val restorer = if (shelves.any { it.row.key == lastShelf && it.items is Loadable.Ready }) {
        Modifier.focusRestorer(lastShelfFocus)
    } else {
        Modifier.focusRestorer()
    }
    val pivot = with(LocalDensity.current) { mediaShelfCardTop().toPx() }
    val spec = remember(pivot) { ShelfPivotSpec(pivot) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier
                .bleedToEnd(CasaSpace.edgeHorizontal)
                .fillMaxSize()
                .onFocusChanged { if (!it.hasFocus) focused.key?.let { lastShelf = it } }
                .then(restorer)
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            items(shelves, key = { it.row.key }, contentType = { if (it.items is Loadable.Ready) "shelf" else "skeleton" }) { shelf ->
                Shelf(
                    row = shelf.row,
                    items = shelf.items,
                    baseUrl = baseUrl,
                    onItem = { item ->
                        lastShelf = shelf.row.key
                        onItem(item)
                    },
                    modifier = Modifier
                        .onFocusChanged { if (it.hasFocus) focused.key = shelf.row.key }
                        .then(if (shelf.row.key == lastShelf) Modifier.focusRequester(lastShelfFocus) else Modifier),
                )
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

@Composable
private fun Message(text: String, action: @Composable () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.large),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            Text(text = text, style = CasaType.rowTitle, color = CasaColors.textSecondary)
            action()
        }
    }
}

private val previewRows = listOf("Recently played", "Recently added albums", "Random artists").map {
    HomeRow(itemId = it, provider = "recommendations", name = it, subtitle = null, enabledByDefault = true)
}

@Composable
private fun HomePreview(rows: Loadable<List<HomeShelf>>) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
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
