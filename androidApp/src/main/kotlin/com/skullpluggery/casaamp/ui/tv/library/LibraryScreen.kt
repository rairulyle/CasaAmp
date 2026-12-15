package com.skullpluggery.casaamp.ui.tv.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.FocusedCard
import com.skullpluggery.casaamp.ui.common.LibraryTab
import com.skullpluggery.casaamp.ui.common.MediaCard
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.TrackActions
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.TrackRowHeight
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewTrackActions
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.rememberSkeletonPulse
import com.skullpluggery.casaamp.ui.common.rememberTrackListSpec
import com.skullpluggery.casaamp.ui.common.slotScrollDistance
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.tv.panels.fadingEdges
import kotlinx.coroutines.flow.first

private const val COLUMNS = 6
private const val LOAD_MORE_ROWS = 2
private const val LOAD_AHEAD = LOAD_MORE_ROWS * COLUMNS
private const val FOOTER_KEY = "footer"
private const val SKELETON_GRID_ROWS = 2

private val LibraryKind.label: Int
    @StringRes get() = when (this) {
        LibraryKind.ARTISTS -> R.string.library_tab_artists
        LibraryKind.ALBUMS -> R.string.library_tab_albums
        LibraryKind.PLAYLISTS -> R.string.library_tab_playlists
        LibraryKind.TRACKS -> R.string.library_tab_tracks
        LibraryKind.RADIO -> R.string.library_tab_radio
    }

private val LibraryKind.empty: Int
    @StringRes get() = when (this) {
        LibraryKind.ARTISTS -> R.string.library_empty_artists
        LibraryKind.ALBUMS -> R.string.library_empty_albums
        LibraryKind.PLAYLISTS -> R.string.library_empty_playlists
        LibraryKind.TRACKS -> R.string.library_empty_tracks
        LibraryKind.RADIO -> R.string.library_empty_radio
    }

private enum class LibraryArea { Tabs, Content }

@Composable
fun LibraryScreen(
    tab: LibraryTab,
    baseUrl: String,
    onSelect: (LibraryKind) -> Unit,
    onLoadMore: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: TrackActions,
) {
    /* Focus coming back to the screen (from the rail, the mini-player or an item page) returns to the area it left. */
    var lastArea by rememberSaveable { mutableStateOf(LibraryArea.Tabs) }
    val tabsFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val tabStates = rememberSaveableStateHolder()
    var contentFocused by remember { mutableStateOf(false) }
    BackHandler(enabled = contentFocused) { tabsFocus.requestFocus() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer(if (lastArea == LibraryArea.Content) contentFocus else tabsFocus)
            .focusGroup(),
    ) {
        LibraryTabs(
            selected = tab.kind,
            onSelect = onSelect,
            modifier = Modifier.onFocusChanged { if (it.hasFocus) lastArea = LibraryArea.Tabs }.focusRequester(tabsFocus),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onFocusChanged {
                    contentFocused = it.hasFocus
                    if (it.hasFocus) lastArea = LibraryArea.Content
                }
                .focusRequester(contentFocus)
                .focusGroup(),
        ) {
            tabStates.SaveableStateProvider(tab.kind.name) {
                TabContent(tab, baseUrl, onLoadMore, onItem, trackActions)
            }
        }
    }
}

@Composable
private fun LibraryTabs(selected: LibraryKind, onSelect: (LibraryKind) -> Unit, modifier: Modifier) {
    val selectedFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .focusRestorer(selectedFocus)
            .focusGroup()
            .padding(horizontal = CasaSpace.control, vertical = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        LibraryKind.entries.forEach { kind ->
            LibraryTabPill(
                label = stringResource(kind.label),
                selected = kind == selected,
                onClick = { focusManager.moveFocus(FocusDirection.Down) },
                modifier = Modifier
                    .onFocusChanged { if (it.isFocused) onSelect(kind) }
                    .then(if (kind == selected) Modifier.focusRequester(selectedFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun LibraryTabPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(CasaSpace.pillShape),
        colors = CasaFocus.colors(
            container = if (selected) CasaColors.glass else Color.Transparent,
            content = if (selected) CasaColors.text else CasaColors.textSecondary,
        ),
        border = CasaFocus.border(CasaSpace.pillShape),
        scale = CasaFocus.scale,
    ) {
        Text(
            text = label,
            style = CasaType.body,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
        )
    }
}

@Composable
private fun TabContent(tab: LibraryTab, baseUrl: String, onLoadMore: () -> Unit, onItem: (MediaItem) -> Unit, trackActions: TrackActions) {
    val page = tab.page
    when {
        page.items.isNotEmpty() ->
            if (tab.kind == LibraryKind.TRACKS) {
                TrackList(page, baseUrl, onLoadMore, onItem, trackActions)
            } else {
                CardGrid(page, baseUrl, onLoadMore, onItem)
            }
        page.failed -> Message(stringResource(R.string.library_failed)) {
            CasaPill(text = stringResource(R.string.action_retry), onClick = onLoadMore)
        }
        page.endReached -> Message(stringResource(tab.kind.empty))
        tab.kind == LibraryKind.TRACKS -> SkeletonTrackRows(modifier = Modifier.padding(CasaSpace.control))
        else -> SkeletonGrid()
    }
}

/* Moves the grid a whole row at a time, so a row is never cut through at the top edge under the tabs.
   The row pitch is read from the laid out grid because card height depends on the font scale. */
@OptIn(ExperimentalFoundationApi::class)
private class GridRowSpec(private val room: Float, private val state: LazyGridState) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val info = state.layoutInfo
        val rowHeight = info.visibleItemsInfo.firstOrNull()?.size?.height?.toFloat() ?: size
        return slotScrollDistance(offset, rowHeight, containerSize, room, rowHeight + info.mainAxisItemSpacing)
    }
}

@Composable
private fun LoadMoreWhenNearTheEnd(page: PagedList.State<MediaItem>, lastVisible: () -> Int, ahead: Int, onLoadMore: () -> Unit) {
    val count = page.items.size
    LaunchedEffect(count, page.endReached, page.failed) {
        if (page.endReached || page.failed) return@LaunchedEffect
        snapshotFlow(lastVisible).first { it >= count - ahead }
        onLoadMore()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardGrid(page: PagedList.State<MediaItem>, baseUrl: String, onLoadMore: () -> Unit, onItem: (MediaItem) -> Unit) {
    /* As in a shelf, the focused card is noted without state and becomes the restore target only when
       focus leaves the grid or a card is opened. */
    var restoreUri by rememberSaveable { mutableStateOf<String?>(null) }
    val focused = remember { FocusedCard() }
    val lastFocused = remember { FocusRequester() }
    val restoreTarget = page.items.firstOrNull { it.uri == restoreUri }?.uri ?: page.items.first().uri
    val state = rememberLazyGridState()
    val room = with(LocalDensity.current) { CasaSpace.control.toPx() }
    val spec = remember(state, room) { GridRowSpec(room, state) }
    val rowPitch by remember(state) {
        derivedStateOf { state.layoutInfo.let { info -> info.visibleItemsInfo.firstOrNull()?.let { it.size.height + info.mainAxisItemSpacing } ?: 0 } }
    }
    LoadMoreWhenNearTheEnd(page, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }, LOAD_AHEAD, onLoadMore)
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdges(top = false, bottom = state.canScrollForward)
                .onFocusChanged { if (!it.hasFocus) focused.uri?.let { restoreUri = it } }
                .focusRestorer(lastFocused)
                .focusGroup(),
            /* The extra row at the end lets the last row scroll to a whole slot, as a shelf's last card does. */
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = CasaSpace.control,
                end = CasaSpace.control,
                bottom = CasaSpace.control + with(LocalDensity.current) { rowPitch.toDp() },
            ),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            items(page.items, key = { it.uri }, contentType = { "card" }) { item ->
                val url = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S256) }
                MediaCard(
                    item = item,
                    artUrl = url,
                    onClick = {
                        restoreUri = item.uri
                        onItem(item)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.hasFocus) focused.uri = item.uri }
                        .then(if (item.uri == restoreTarget) Modifier.focusRequester(lastFocused) else Modifier),
                )
            }
            if (page.failed || page.loading) {
                item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_KEY) {
                    PageFooter(failed = page.failed, onRetry = onLoadMore)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackList(
    page: PagedList.State<MediaItem>,
    baseUrl: String,
    onLoadMore: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: TrackActions,
) {
    var restoreUri by rememberSaveable { mutableStateOf<String?>(null) }
    val focused = remember { FocusedCard() }
    val lastFocused = remember { FocusRequester() }
    val restoreTarget = page.items.firstOrNull { it.uri == restoreUri }?.uri ?: page.items.first().uri
    val state = rememberLazyListState()
    val spec = rememberTrackListSpec()
    LoadMoreWhenNearTheEnd(page, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }, LOAD_AHEAD, onLoadMore)
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdges(top = false, bottom = state.canScrollForward)
                .onFocusChanged { if (!it.hasFocus) focused.uri?.let { restoreUri = it } }
                .focusRestorer(lastFocused)
                .focusGroup(),
            /* The extra row at the end lets the last track scroll to a whole slot, as a shelf's last card does. */
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = CasaSpace.control,
                end = CasaSpace.control,
                bottom = CasaSpace.control + TrackRowHeight + CasaSpace.small,
            ),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            items(page.items, key = { it.uri }, contentType = { "track" }) { track ->
                val url = remember(baseUrl, track) { artworkUrl(baseUrl, track.art, ArtSize.S160) }
                TrackRow(
                    track = track,
                    artUrl = url,
                    number = null,
                    onClick = {
                        restoreUri = track.uri
                        onItem(track)
                    },
                    actions = trackActions,
                    modifier = Modifier
                        .onFocusChanged { if (it.hasFocus) focused.uri = track.uri }
                        .then(if (track.uri == restoreTarget) Modifier.focusRequester(lastFocused) else Modifier),
                )
            }
            if (page.failed || page.loading) {
                item(key = FOOTER_KEY, contentType = FOOTER_KEY) { PageFooter(failed = page.failed, onRetry = onLoadMore) }
            }
        }
    }
}

@Composable
private fun PageFooter(failed: Boolean, onRetry: () -> Unit) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.small)) {
        if (failed) {
            CasaPill(text = stringResource(R.string.action_retry), onClick = onRetry)
        } else {
            Text(text = stringResource(R.string.library_loading), style = CasaType.caption, color = CasaColors.textTertiary)
        }
    }
}

@Composable
private fun SkeletonGrid() {
    val pulse by rememberSkeletonPulse()
    Column(
        modifier = Modifier.padding(CasaSpace.control).graphicsLayer { alpha = pulse },
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        repeat(SKELETON_GRID_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                repeat(COLUMNS) {
                    Column(modifier = Modifier.weight(1f)) {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(CasaColors.glass, CasaSpace.cardShape))
                        Spacer(modifier = Modifier.height(CasaSpace.control))
                        Box(modifier = Modifier.fillMaxWidth(0.75f).height(CasaSpace.medium).background(CasaColors.glass, CasaSpace.cardShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.large),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
    ) {
        Text(text = text, style = CasaType.rowTitle, color = CasaColors.textSecondary)
        action()
    }
}

private fun previewCards(type: MediaType, count: Int) = (1..count).map {
    previewItem(type, listOf("Quiet Hours", "Harbour FM", "The Very Long Drive North Through the Night", "Untitled Sessions")[it % 4] + " $it", "The Example Band")
}

private fun previewTab(kind: LibraryKind, items: List<MediaItem>, loading: Boolean = false, failed: Boolean = false, endReached: Boolean = true) =
    LibraryTab(kind, PagedList.State(items, loading = loading, failed = failed, endReached = endReached))

@Composable
private fun LibraryPreview(tab: LibraryTab) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
            LibraryScreen(tab = tab, baseUrl = "", onSelect = {}, onLoadMore = {}, onItem = {}, trackActions = previewTrackActions)
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryArtistsPreview() = LibraryPreview(previewTab(LibraryKind.ARTISTS, previewCards(MediaType.ARTIST, 14)))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryAlbumsPreview() = LibraryPreview(previewTab(LibraryKind.ALBUMS, previewCards(MediaType.ALBUM, 14), loading = true, endReached = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryPlaylistsPreview() = LibraryPreview(previewTab(LibraryKind.PLAYLISTS, previewCards(MediaType.PLAYLIST, 6)))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryTracksPreview() = LibraryPreview(previewTab(LibraryKind.TRACKS, previewTracks, failed = true, endReached = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryRadioPreview() = LibraryPreview(previewTab(LibraryKind.RADIO, previewCards(MediaType.RADIO, 5)))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryLoadingPreview() = LibraryPreview(previewTab(LibraryKind.ALBUMS, emptyList(), loading = true, endReached = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryTracksLoadingPreview() = LibraryPreview(previewTab(LibraryKind.TRACKS, emptyList(), loading = true, endReached = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryFailedPreview() = LibraryPreview(previewTab(LibraryKind.ARTISTS, emptyList(), failed = true, endReached = false))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryEmptyPreview() = LibraryPreview(previewTab(LibraryKind.RADIO, emptyList()))
