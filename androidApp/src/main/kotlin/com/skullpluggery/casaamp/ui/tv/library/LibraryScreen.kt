package com.skullpluggery.casaamp.ui.tv.library

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.FocusMemory
import com.skullpluggery.casaamp.ui.common.LibraryTab
import com.skullpluggery.casaamp.ui.common.LocalContentScroll
import com.skullpluggery.casaamp.ui.common.MediaCard
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.TrackActions
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewTrackActions
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.rememberSkeletonPulse
import com.skullpluggery.casaamp.ui.common.skeletonOverflow
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.frame.CollapsingHeroText
import com.skullpluggery.casaamp.ui.tv.frame.LocalHero
import com.skullpluggery.casaamp.ui.tv.frame.heroHeights
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

private const val COLUMNS = 6
private const val LOAD_MORE_ROWS = 2
private const val LOAD_AHEAD = LOAD_MORE_ROWS * COLUMNS
private const val FOOTER_KEY = "footer"
private const val SKELETON_GRID_ROWS = 2
private val tabsHeight = 56.dp

/* How much of the tabs' row under its pills lies over the scrolled list's top edge: the pills stop just above it. */
private val tabsOverlap = 8.dp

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
    onOpen: (LibraryKind) -> Unit,
    onLoadMore: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: TrackActions,
) {
    // Focus coming back to the screen (from the top bar or an item page) returns to the area it left.
    var lastArea by rememberSaveable { mutableStateOf(LibraryArea.Tabs) }
    val tabsFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val tabStates = rememberSaveableStateHolder()
    val hero = LocalHero.current
    val scroll = LocalContentScroll.current
    val heights = heroHeights()
    val lead = heights.expanded + tabsHeight - heights.compact
    val leadPx = with(LocalDensity.current) { lead.roundToPx() }
    val scrolled = { (1 - (scroll?.target?.leadShown ?: 1f)) * leadPx }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer(if (lastArea == LibraryArea.Content && !entersFirstRow()) contentFocus else tabsFocus)
            .focusGroup(),
    ) {
        LibraryTabs(
            selected = tab.kind,
            contentFocusable = tab.page.items.isNotEmpty() || tab.page.failed,
            contentFocus = contentFocus,
            onSelect = onSelect,
            onOpen = onOpen,
            /* They move up with the first row, then stay above the scrolled list. */
            modifier = Modifier
                .offset { IntOffset(0, maxOf(heights.expanded.toPx() - scrolled(), (heights.compact - tabsHeight + tabsOverlap).toPx()).roundToInt()) }
                .onFocusChanged { if (it.hasFocus) lastArea = LibraryArea.Tabs }
                .focusRequester(tabsFocus),
        )
        /* The list's own top edge is where rows rest once scrolled, and it never moves: at the top its first row
           stands lower by the lead, which scrolls away with it. */
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = heights.compact)
                .onFocusChanged { if (it.hasFocus) lastArea = LibraryArea.Content }
                .focusRequester(contentFocus)
                .focusGroup(),
        ) {
            tabStates.SaveableStateProvider(tab.kind.name) {
                TabContent(tab, baseUrl, lead, onLoadMore, onItem, trackActions) {
                    tabsFocus.tryRequestFocus()
                    onLoadMore()
                }
            }
        }
        CollapsingHeroText(hero = hero(), heights = heights, scrolled = scrolled, nameLines = 1, singleLine = true)
    }
}

@Composable
private fun LibraryTabs(
    selected: LibraryKind,
    contentFocusable: Boolean,
    contentFocus: FocusRequester,
    onSelect: (LibraryKind) -> Unit,
    onOpen: (LibraryKind) -> Unit,
    modifier: Modifier,
) {
    val selectedFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    Row(
        modifier = modifier
            .focusRestorer(selectedFocus)
            .focusGroup()
            .height(tabsHeight)
            .padding(horizontal = CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        LibraryKind.entries.forEach { kind ->
            CasaPill(
                text = stringResource(kind.label),
                selected = kind == selected,
                onClick = {
                    onOpen(kind)
                    if (contentFocusable) focusManager.moveFocus(FocusDirection.Down)
                },
                /* The list reaches up behind the tabs, so by position alone it is not below them. */
                modifier = Modifier
                    .focusProperties { down = contentFocus }
                    .onFocusChanged { if (it.isFocused) onSelect(kind) }
                    .then(if (kind == selected) Modifier.focusRequester(selectedFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun TabContent(
    tab: LibraryTab,
    baseUrl: String,
    lead: Dp,
    onLoadMore: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: TrackActions,
    onRetryFirstPage: () -> Unit,
) {
    val page = tab.page
    when {
        page.items.isNotEmpty() ->
            if (tab.kind == LibraryKind.TRACKS) {
                TrackList(page, baseUrl, lead, onLoadMore, onItem, trackActions)
            } else {
                CardGrid(page, baseUrl, lead, onLoadMore, onItem)
            }
        else -> Box(modifier = Modifier.fillMaxSize().padding(top = lead)) {
            when {
                page.failed -> ScreenMessage(stringResource(R.string.library_failed)) {
                    CasaPill(text = stringResource(R.string.action_retry), onClick = onRetryFirstPage)
                }
                page.endReached -> ScreenMessage(stringResource(tab.kind.empty))
                tab.kind == LibraryKind.TRACKS -> SkeletonTrackRows(modifier = Modifier.padding(CasaSpace.control))
                else -> SkeletonGrid()
            }
        }
    }
}

/* What the card grid and the track list share: focus memory by uri, the last item (Retry in the footer
   puts focus back on it) and loading the next page when the end comes into view. */
private class PagedItems(
    val page: PagedList.State<MediaItem>,
    private val memory: FocusMemory,
    private val restoreKey: String,
    private val lastItemFocus: FocusRequester,
    private val onItem: (MediaItem) -> Unit,
    private val onLoadMore: () -> Unit,
) {
    val showsFooter: Boolean get() = page.failed || page.loading

    fun list(): Modifier = Modifier.remembersFocus(memory, restoreKey)

    fun item(item: MediaItem): Modifier = memory.child(item.uri, restoreKey)
        .then(if (item.uri == page.items.last().uri) Modifier.focusRequester(lastItemFocus) else Modifier)

    fun open(item: MediaItem) {
        memory.opened(item.uri)
        onItem(item)
    }

    @Composable
    fun Footer() {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.small)) {
            if (page.failed) {
                CasaPill(
                    text = stringResource(R.string.action_retry),
                    onClick = {
                        lastItemFocus.tryRequestFocus()
                        onLoadMore()
                    },
                )
            } else {
                Text(text = stringResource(R.string.library_loading), style = CasaType.caption, color = CasaTheme.colors.textTertiary)
            }
        }
    }
}

@Composable
private fun rememberPagedItems(
    page: PagedList.State<MediaItem>,
    lastVisible: () -> Int,
    onItem: (MediaItem) -> Unit,
    onLoadMore: () -> Unit,
): PagedItems {
    val memory = rememberFocusMemory()
    val lastItemFocus = remember { FocusRequester() }
    val count = page.items.size
    LaunchedEffect(page.offset, page.endReached, page.failed) {
        if (page.endReached || page.failed) return@LaunchedEffect
        snapshotFlow(lastVisible).first { it >= count - LOAD_AHEAD }
        onLoadMore()
    }
    val restoreKey = memory.savedKey { key -> page.items.any { it.uri == key } } ?: page.items.first().uri
    return PagedItems(page, memory, restoreKey, lastItemFocus, onItem, onLoadMore)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardGrid(page: PagedList.State<MediaItem>, baseUrl: String, lead: Dp, onLoadMore: () -> Unit, onItem: (MediaItem) -> Unit) {
    val state = rememberLazyGridState()
    val paged = rememberPagedItems(page, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }, onItem, onLoadMore)
    val rowHeight by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: 0 } }
    ReportScroll(state, with(LocalDensity.current) { lead.roundToPx() })
    AlignedScrolling(state, lead) { endRoom ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(CasaSpace.medium, state::bottomCut)
                .then(paged.list()),
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = lead + ScrollRoom,
                end = CasaSpace.control,
                bottom = endRoom(with(LocalDensity.current) { rowHeight.toDp() }),
            ),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            items(page.items, key = { it.uri }, contentType = { "card" }) { item ->
                val url = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S256) }
                MediaCard(
                    item = item,
                    artUrl = url,
                    onClick = { paged.open(item) },
                    modifier = Modifier.fillMaxWidth().then(paged.item(item)),
                )
            }
            if (paged.showsFooter) {
                item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_KEY) { paged.Footer() }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackList(
    page: PagedList.State<MediaItem>,
    baseUrl: String,
    lead: Dp,
    onLoadMore: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: TrackActions,
) {
    val state = rememberLazyListState()
    val paged = rememberPagedItems(page, { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }, onItem, onLoadMore)
    ReportScroll(state, with(LocalDensity.current) { lead.roundToPx() })
    AlignedScrolling(state, lead) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(CasaSpace.small, state::bottomCut)
                .then(paged.list()),
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = lead + ScrollRoom,
                end = CasaSpace.control,
                bottom = endRoom(ExpandableRowHeight),
            ),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            items(page.items, key = { it.uri }, contentType = { "track" }) { track ->
                val url = remember(baseUrl, track) { artworkUrl(baseUrl, track.art, ArtSize.S160) }
                TrackRow(
                    track = track,
                    artUrl = url,
                    number = null,
                    onClick = { paged.open(track) },
                    actions = trackActions,
                    modifier = paged.item(track),
                )
            }
            if (paged.showsFooter) {
                item(key = FOOTER_KEY, contentType = FOOTER_KEY) { paged.Footer() }
            }
        }
    }
}

@Composable
private fun SkeletonGrid() {
    val pulse by rememberSkeletonPulse()
    Column(
        modifier = Modifier.skeletonOverflow().padding(CasaSpace.control).graphicsLayer {
            alpha = pulse
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        repeat(SKELETON_GRID_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                repeat(COLUMNS) {
                    Column(modifier = Modifier.weight(1f)) {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                        Spacer(modifier = Modifier.height(CasaSpace.control))
                        Box(modifier = Modifier.fillMaxWidth(0.75f).height(CasaSpace.medium).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                    }
                }
            }
        }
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
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            LibraryScreen(tab = tab, baseUrl = "", onSelect = {}, onOpen = {}, onLoadMore = {}, onItem = {}, trackActions = previewTrackActions)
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
