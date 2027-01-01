package com.skullpluggery.casaamp.ui.tv.library

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.LetterIndex
import com.skullpluggery.casaamp.core.library.LetterStart
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.inWholeRows
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.BrowseTab
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.FocusMemory
import com.skullpluggery.casaamp.ui.common.Follows
import com.skullpluggery.casaamp.ui.common.IndexBarWidth
import com.skullpluggery.casaamp.ui.common.LIBRARY_COLUMNS
import com.skullpluggery.casaamp.ui.common.LibraryTab
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.MediaCard
import com.skullpluggery.casaamp.ui.common.QualitiesInView
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ScrollingChips
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.SortControl
import com.skullpluggery.casaamp.ui.common.SourceButton
import com.skullpluggery.casaamp.ui.common.StaysAtStart
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.likeIcon
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewMediaActions
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.rememberSkeletonPulse
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.reportsFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.skeletonOverflow
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.topCut
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val LOAD_MORE_ROWS = 6
private const val LOAD_AHEAD = LOAD_MORE_ROWS * LIBRARY_COLUMNS
private const val HEADER_KEY = "header"
private const val CARD_TYPE = "card"
private const val FOOTER_KEY = "footer"
private const val JUMP_FOCUS_FRAMES = 30
private const val SKELETON_GRID_ROWS = 2
private const val GENRE_TILE_ASPECT = 16f / 9f
private const val RELOADING_ALPHA = 0.4f
internal val tabsHeight = 56.dp
private val tabGap = 3.dp
private val iconChipSize = 40.dp
private val iconChipIconSize = 20.dp

private val LibraryKind.label: Int
    @StringRes get() = when (this) {
        LibraryKind.ARTISTS -> R.string.library_tab_artists
        LibraryKind.ALBUMS -> R.string.library_tab_albums
        LibraryKind.PLAYLISTS -> R.string.library_tab_playlists
        LibraryKind.TRACKS -> R.string.library_tab_tracks
        LibraryKind.RADIO -> R.string.library_tab_radio
        LibraryKind.GENRES -> R.string.library_tab_genres
        LibraryKind.AUDIOBOOKS -> R.string.library_tab_audiobooks
        LibraryKind.PODCASTS -> R.string.library_tab_podcasts
    }

private val LibraryKind.empty: Int
    @StringRes get() = when (this) {
        LibraryKind.ARTISTS -> R.string.library_empty_artists
        LibraryKind.ALBUMS -> R.string.library_empty_albums
        LibraryKind.PLAYLISTS -> R.string.library_empty_playlists
        LibraryKind.TRACKS -> R.string.library_empty_tracks
        LibraryKind.RADIO -> R.string.library_empty_radio
        LibraryKind.GENRES -> R.string.library_empty_genres
        LibraryKind.AUDIOBOOKS -> R.string.library_empty_audiobooks
        LibraryKind.PODCASTS -> R.string.library_empty_podcasts
    }

private val LibraryTab.likesNothing: Boolean get() = likedOnly && page.endReached && page.items.isEmpty()

private enum class LibraryArea { Tabs, Content }

internal suspend fun FocusRequester.requestOnceLaidOut(isWanted: () -> Boolean = { true }) {
    repeat(JUMP_FOCUS_FRAMES) {
        withFrameNanos {}
        if (!isWanted() || tryRequestFocus()) return
    }
}

@Composable
fun LibraryScreen(
    tab: LibraryTab,
    baseUrl: String,
    onSelect: (LibraryKind) -> Unit,
    onOpen: (LibraryKind) -> Unit,
    onLoadMore: () -> Unit,
    onLoadBefore: () -> Unit,
    onSort: (SortOrder) -> Unit,
    onSource: (String?) -> Unit,
    onLikedOnly: (Boolean) -> Unit,
    onJump: (LetterStart) -> MediaItem?,
    onToTop: () -> Unit,
    onItem: (MediaItem) -> Unit,
    trackActions: MediaActions,
    browse: BrowseTab = BrowseTab(),
    browseActions: BrowseActions = BrowseActions(),
) {
    // Focus coming back to the screen (from the top bar or an item page) returns to the area it left.
    var lastArea by rememberSaveable { mutableStateOf(LibraryArea.Tabs) }
    val tabsFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val tabStates = rememberSaveableStateHolder()
    val likedOnlyFocus = remember { FocusRequester() }
    val indexed = remember { IndexedList() }
    val scope = rememberCoroutineScope()
    /* Nothing there takes focus, so focus goes to the heart that brings the rest back. */
    val listFocus = if (tab.likesNothing && !browse.selected) likedOnlyFocus else contentFocus
    val shownTab by rememberUpdatedState(tab)
    val frame = LocalFrame.current
    /* The list that focus waits to see replaced by the one opened at a letter, unless a key takes focus elsewhere meanwhile. */
    var leavesList by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(leavesList) {
        val from = leavesList ?: return@LaunchedEffect
        snapshotFlow { shownTab }.first { it.load != from && !it.reloading && (it.page.items.isNotEmpty() || it.page.failed) }
        contentFocus.requestOnceLaidOut()
        leavesList = null
    }
    val touch = byTouch()
    /* What focus was on can leave the library: the last item of a tab, and then the tab. */
    val emptied = !browse.selected && lastArea == LibraryArea.Content && tab.page.endReached && tab.page.items.isEmpty()
    var openTab by remember { mutableStateOf(tab.kind) }
    val tabLeft = openTab !in tab.kinds
    LaunchedEffect(emptied, tabLeft, tab.kind) {
        openTab = tab.kind
        if ((emptied || tabLeft) && !touch && !frame.barFocused) tabsFocus.requestOnceLaidOut()
    }
    val layout = LocalWindowLayout.current
    val inFolder = browse.selected && browse.place.inFolder
    DisposableEffect(frame, inFolder) {
        if (inFolder) frame.innerPage = R.string.library_tab_browse
        onDispose { if (inFolder) frame.innerPage = null }
    }
    BackHandler(enabled = backGoesUp(inFolder, inContent = lastArea == LibraryArea.Content && !frame.barFocused, touch = touch), onBack = browseActions.up)
    val reloading = tab.reloading && !browse.selected
    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer(if (lastArea == LibraryArea.Content && !entersFirstRow()) listFocus else tabsFocus)
            .focusGroup(),
    ) {
        LibraryTabs(
            tab = tab,
            browse = browse,
            onSelect = onSelect,
            onSelectBrowse = browseActions.select,
            onOpenBrowse = {
                browseActions.select()
                contentFocus.tryRequestFocus()
            },
            onOpen = {
                onOpen(it)
                listFocus.tryRequestFocus()
            },
            onSort = onSort,
            onSource = onSource,
            onLikedOnly = onLikedOnly,
            tabsFocus = tabsFocus,
            likedOnlyFocus = likedOnlyFocus,
            sortFocus = sortFocus,
            modifier = Modifier.onFocusChanged { if (it.hasFocus) lastArea = LibraryArea.Tabs },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onFocusChanged { if (it.hasFocus) lastArea = LibraryArea.Content },
        ) {
            Box(
                modifier = Modifier
                    .focusRequester(contentFocus)
                    .then(if (reloading) Modifier.focusProperties { onEnter = { cancelFocusChange() } } else Modifier)
                    .focusGroup()
                    .alpha(if (reloading) RELOADING_ALPHA else 1f),
            ) {
                if (browse.selected) {
                    BrowseContent(browse.place, tabStates, baseUrl, browseActions, trackActions, onItem, tabsFocus)
                } else tabStates.SaveableStateProvider("${tab.kind}/${tab.load}") {
                    TabContent(tab, indexed, baseUrl, Paging(onLoadMore, onLoadBefore, onToTop), onItem, trackActions, tabsFocus, sortFocus) {
                        tabsFocus.tryRequestFocus()
                        onLoadMore()
                    }
                }
            }
            if (!browse.selected && !tab.letters.isEmpty) key(tab.kind) {
                /* Where the letter picked last begins, and the list it leaves for that. */
                var picked by remember { mutableStateOf<LetterPicked?>(null) }
                IndexBar(
                    index = tab.letters,
                    current = { picked -> indexed.shown?.let { tab.letters.letterAt(it.first(), picked) } },
                    onPick = { start ->
                        leavesList = null
                        val item = onJump(start)
                        picked = LetterPicked(item, tab.load)
                        if (item != null) scope.launch { indexed.shown?.show(item.uri) }
                    },
                    onOpen = {
                        val last = picked
                        when {
                            last == null -> contentFocus.tryRequestFocus()
                            last.item == null -> leavesList = last.load
                            indexed.shown?.focus(last.item.uri) != true -> contentFocus.tryRequestFocus()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = IndexBarWidth - layout.indexBarInList)
                        .padding(top = ScrollRoom, bottom = if (layout.sectionsBelow) 0.dp else layout.edges.bottom)
                        .onFocusChanged {
                            if (it.hasFocus) return@onFocusChanged
                            picked = null
                            if (frame.movingByKey) leavesList = null
                        }
                        .focusProperties {
                            up = sortFocus
                            /* It is entered from beside it; the way down from the order is into the list. */
                            onEnter = { if (requestedFocusDirection == FocusDirection.Down) contentFocus.tryRequestFocus() }
                        }
                        .focusGroup(),
                )
            }
        }
    }
}

/* The item a picked letter led to, or null where the list numbered `load` gives way to one that opens there. */
private class LetterPicked(val item: MediaItem?, val load: Int)

/* What the index bar does with the list beside it, which is another one after a letter that was not loaded. */
@Stable
internal class IndexedList {
    var shown by mutableStateOf<Shown?>(null)

    /* `first` are the places in the whole list of the first row on screen; `show` and `focus` take a loaded item's uri. */
    class Shown(val first: () -> IntRange, val show: suspend (String) -> Unit, val focus: (String) -> Boolean)
}

@Composable
private fun ReportIndexed(to: IndexedList?, first: () -> IntRange, show: suspend (String) -> Unit, focus: (String) -> Boolean) {
    if (to == null) return
    val latest by rememberUpdatedState(Triple(first, show, focus))
    DisposableEffect(to) {
        val shown = IndexedList.Shown({ latest.first() }, { latest.second(it) }, { latest.third(it) })
        to.shown = shown
        onDispose { if (to.shown === shown) to.shown = null }
    }
}

/* The order of the tab that shows stands at the end of the row. Focus selects a tab, so going there along the row ends
   on the last tab and its order; Up from the list (see `leadsUp`) reaches the order of any other. */
@Composable
private fun LibraryTabs(
    tab: LibraryTab,
    browse: BrowseTab,
    onSelect: (LibraryKind) -> Unit,
    onSelectBrowse: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpen: (LibraryKind) -> Unit,
    onSort: (SortOrder) -> Unit,
    onSource: (String?) -> Unit,
    onLikedOnly: (Boolean) -> Unit,
    tabsFocus: FocusRequester,
    likedOnlyFocus: FocusRequester,
    sortFocus: FocusRequester,
    modifier: Modifier,
) {
    val selectedFocus = remember { FocusRequester() }
    /* Set by hand: the row of tabs goes on under the controls, so a search to the left does not find it. From the heart it is
       the chosen tab and not the nearest: focus selects a tab, so any other would change the list on the way. Browse, the
       last tab where it is offered, has no controls. */
    val besideTabs = !LocalWindowLayout.current.chipsBelowTabs
    TabsAndChips(modifier) { tabsModifier ->
        /* Where they do not fit, the tabs scroll and the chips beside them stay whole. */
        ScrollingChips(
            chosen = if (browse.selected) tab.kinds.size else tab.kinds.indexOf(tab.kind),
            gap = tabGap,
            startRoom = CasaSpace.control,
            endRoom = CasaSpace.small,
            modifier = tabsModifier,
            rowModifier = Modifier.focusRequester(tabsFocus).focusRestorer(selectedFocus).focusGroup(),
        ) {
            tab.kinds.forEach { kind ->
                val selected = kind == tab.kind && !browse.selected
                CasaPill(
                    text = stringResource(kind.label),
                    selected = selected,
                    onClick = { onOpen(kind) },
                    modifier = Modifier
                        .onFocusChanged { if (it.isFocused) onSelect(kind) }
                        .then(if (selected) Modifier.focusRequester(selectedFocus) else Modifier)
                        .then(if (tab.likesNothing && !browse.selected) Modifier.focusProperties { down = likedOnlyFocus } else Modifier)
                        .leadsOn(likedOnlyFocus.takeIf { besideTabs && !browse.offered && kind == tab.kinds.last() }),
                )
            }
            if (browse.offered) {
                CasaPill(
                    text = stringResource(R.string.library_tab_browse),
                    selected = browse.selected,
                    onClick = onOpenBrowse,
                    modifier = Modifier
                        .onFocusChanged { if (it.isFocused) onSelectBrowse() }
                        .then(if (browse.selected) Modifier.focusRequester(selectedFocus) else Modifier),
                )
            }
        }
        if (browse.selected) return@TabsAndChips
        Row(
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CasaIconButton(
                icon = likeIcon(tab.likedOnly),
                contentDescription = stringResource(R.string.library_liked_only),
                onClick = { onLikedOnly(!tab.likedOnly) },
                size = iconChipSize,
                iconSize = iconChipIconSize,
                tint = if (tab.likedOnly) CasaTheme.colors.accent else null,
                modifier = Modifier.focusRequester(likedOnlyFocus).leadsBack(tabsFocus.takeIf { besideTabs }).semantics { selected = tab.likedOnly },
            )
            if (tab.source.options.isNotEmpty()) SourceButton(source = tab.source, onChoose = onSource, size = iconChipSize, iconSize = iconChipIconSize)
            SortControl(sort = SortChoice(tab.kind.sorts, tab.order, tab.orders), onChoose = onSort, modifier = Modifier.focusRequester(sortFocus).focusGroup())
        }
    }
}

@Composable
private fun TabsAndChips(modifier: Modifier, content: @Composable (tabsModifier: Modifier) -> Unit) {
    if (LocalWindowLayout.current.chipsBelowTabs) {
        Column(modifier = modifier.fillMaxWidth().padding(end = CasaSpace.control), verticalArrangement = Arrangement.spacedBy(CasaSpace.small), horizontalAlignment = Alignment.End) {
            content(Modifier.fillMaxWidth())
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth().height(tabsHeight).padding(end = CasaSpace.control),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content(Modifier.weight(1f))
        }
    }
}

/* What a list keeps free at its end: the focus ring's room, or more where the index bar does not fit in the margin. */
@Composable
private fun endOf(indexed: Boolean): Dp = maxOf(CasaSpace.control, if (indexed) LocalWindowLayout.current.indexBarInList else 0.dp)

internal class Paging(val more: () -> Unit, val before: () -> Unit, val toTop: () -> Unit)

@Composable
private fun TabContent(
    tab: LibraryTab,
    indexed: IndexedList,
    baseUrl: String,
    paging: Paging,
    onItem: (MediaItem) -> Unit,
    trackActions: MediaActions,
    tabsFocus: FocusRequester,
    sortFocus: FocusRequester,
    onRetryFirstPage: () -> Unit,
) {
    val page = tab.page
    when {
        page.items.isNotEmpty() ->
            if (tab.kind == LibraryKind.TRACKS) {
                TrackList(tab, indexed, baseUrl, paging, onItem, trackActions, sortFocus)
            } else {
                CardGrid(tab.page, tab.openAt, baseUrl, paging, onItem, tabsFocus, sortFocus, indexed.takeIf { tab.indexed })
            }
        page.failed -> ScreenMessage(stringResource(R.string.library_failed)) {
            CasaPill(text = stringResource(R.string.action_retry), onClick = onRetryFirstPage)
        }
        page.endReached -> ScreenMessage(stringResource(if (tab.likedOnly) R.string.library_empty_liked else tab.kind.empty))
        tab.kind == LibraryKind.TRACKS -> SkeletonTrackRows(modifier = Modifier.padding(CasaSpace.control))
        tab.kind == LibraryKind.GENRES -> SkeletonGrid(CasaTheme.shapes.card, GENRE_TILE_ASPECT, named = false)
        else -> SkeletonGrid(if (tab.kind == LibraryKind.ARTISTS) CircleShape else CasaTheme.shapes.card)
    }
}

/* What the card grid and the track list share: focus memory by uri, focus on any item by its uri (the Retry at an end
   puts it back on the item beside it) and loading a page when an end comes near. */
internal class PagedItems(
    val page: PagedList.State<MediaItem>,
    private val keys: List<String>,
    private val memory: FocusMemory,
    private val restoreKey: String,
    private val itemFocus: MutableMap<String, FocusRequester>,
    private val retryBeforeFocus: FocusRequester,
    private val retryMoreFocus: FocusRequester,
    private val onItem: (MediaItem) -> Unit,
    private val paging: Paging,
) {
    val showsFooter: Boolean get() = page.failed || page.loading

    fun list(): Modifier = Modifier.remembersFocus(memory, restoreKey)

    private fun focusOf(item: MediaItem): FocusRequester = itemFocus.getOrPut(item.uri) { FocusRequester() }

    fun item(item: MediaItem): Modifier = memory.child(item.uri, restoreKey).focusRequester(focusOf(item))

    fun focus(index: Int) = focusOf(page.items[index]).tryRequestFocus()

    fun focus(uri: String): Boolean = page.items.firstOrNull { it.uri == uri }?.let { focusOf(it).tryRequestFocus() } == true

    fun indexOf(uri: String): Int = page.items.indexOfFirst { it.uri == uri }.coerceAtLeast(0)

    /* Whether focus stays where it is past the loaded rows: it leaves at the list's real first row, and goes to a Retry. */
    fun stopsAtEnd(up: Boolean): Boolean {
        if (!up && page.failed) retryMoreFocus.tryRequestFocus()
        if (up && page.failedBefore) retryBeforeFocus.tryRequestFocus()
        return !up || page.start > 0
    }

    /* Where Up goes from the first row there is: to `top` only once that is the list's real first row. */
    fun above(top: FocusRequester?): FocusRequester? = when {
        page.start == 0 -> top
        page.failedBefore -> retryBeforeFocus
        else -> FocusRequester.Cancel
    }

    fun open(item: MediaItem) {
        memory.opened(item.uri)
        onItem(item)
    }

    /* A page that comes in front is not new: it is what the list was opened without. */
    @Composable
    fun StaysAtStart(first: () -> Pair<Int, Int>, toStart: () -> Unit) = key(page.start) {
        if (page.start == 0) StaysAtStart(keys, memory, first, toStart)
    }

    @Composable
    fun Header() {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.small)) {
            CasaPill(
                text = stringResource(R.string.action_retry),
                onClick = {
                    focus(0)
                    paging.before()
                },
                modifier = Modifier.focusRequester(retryBeforeFocus),
            )
        }
    }

    @Composable
    fun Footer() {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.small)) {
            if (page.failed) {
                CasaPill(
                    text = stringResource(R.string.action_retry),
                    onClick = {
                        focus(page.items.lastIndex)
                        paging.more()
                    },
                    modifier = Modifier.focusRequester(retryMoreFocus),
                )
            } else {
                Text(text = stringResource(R.string.library_loading), style = CasaType.caption, color = CasaTheme.colors.textTertiary)
            }
        }
    }
}

@Composable
internal fun rememberPagedItems(
    page: PagedList.State<MediaItem>,
    openAt: Int,
    visibleKeys: () -> List<Any>,
    lastVisible: () -> Int,
    onItem: (MediaItem) -> Unit,
    paging: Paging,
): PagedItems {
    val memory = rememberFocusMemory()
    val itemFocus = remember { mutableMapOf<String, FocusRequester>() }
    val retryBeforeFocus = remember { FocusRequester() }
    val retryMoreFocus = remember { FocusRequester() }
    val count = page.items.size
    LaunchedEffect(page.start, page.offset, page.endReached, page.failed) {
        if (page.endReached || page.failed) return@LaunchedEffect
        snapshotFlow(lastVisible).first { it >= count - LOAD_AHEAD }
        paging.more()
    }
    /* By key: right after a page came in front, the indices on screen are still those from before it. */
    LaunchedEffect(page.start, page.failedBefore) {
        if (page.start == 0 || page.failedBefore) return@LaunchedEffect
        val nearStart = page.items.take(LOAD_AHEAD).map { it.uri }.toSet()
        snapshotFlow(visibleKeys).first { keys -> keys.any { it in nearStart } }
        paging.before()
    }
    val keys = remember(page.items) { page.items.map { it.uri } }
    memory.Follows(keys)
    val restoreKey = memory.savedKey { key -> page.items.any { it.uri == key } } ?: page.items[openAt].uri
    return PagedItems(page, keys, memory, restoreKey, itemFocus, retryBeforeFocus, retryMoreFocus, onItem, paging)
}

private val LibraryTab.openAt: Int get() = (from - page.start).coerceIn(page.items.indices)

/* A list opened at a letter has no top to scroll to until all before it is loaded. */
@Composable
private fun ReportTop(page: PagedList.State<MediaItem>, paging: Paging, whole: @Composable () -> Unit) {
    if (page.start > 0) ReportScroll(restart = paging.toTop) else whole()
}

/* Up from the first row: to the tabs, or from its right half to the order above it, as from the last card of a list that
   ends before that half: what is liked can be one card, and nothing else leads to the chips of a middle tab. A track's row is as wide as the list
   and leads to the order, with the tabs at its left. Set by hand: while the content still scrolls the first row stands
   over the tabs, and a second quick Up would look past them. */
internal fun Modifier.leadsUp(to: FocusRequester?): Modifier = if (to != null) focusProperties { up = to } else this

private fun Modifier.leadsBack(to: FocusRequester?): Modifier = if (to != null) focusProperties { start = to } else this

private fun Modifier.leadsOn(to: FocusRequester?): Modifier = if (to != null) focusProperties { end = to } else this

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardGrid(
    loaded: PagedList.State<MediaItem>,
    openAt: Int,
    baseUrl: String,
    paging: Paging,
    onItem: (MediaItem) -> Unit,
    tabsFocus: FocusRequester? = null,
    sortFocus: FocusRequester? = null,
    indexed: IndexedList? = null,
) {
    val columns = LocalWindowLayout.current.libraryColumns
    val page = remember(loaded, columns) { loaded.inWholeRows(columns) }
    val shownFrom = page.start - loaded.start
    val opensAt = (openAt - shownFrom).coerceAtLeast(0)
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = opensAt)
    val paged = rememberPagedItems(
        page = page,
        openAt = opensAt,
        visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } },
        lastVisible = { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 },
        onItem = onItem,
        paging = paging,
    )
    QualitiesInView(page.items, keyOf = { page.items[it].uri }, visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } })
    paged.StaysAtStart(first = { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, toStart = { state.requestScrollToItem(0) })
    val rowHeight by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height ?: 0 } }
    val step = { index: Int, up: Boolean ->
        val row = index / columns + (if (page.failedBefore) 1 else 0) + (if (up) -1 else 1)
        if (row >= 0) state.layOutRow(row, CARD_TYPE)
        val next = cardBeside(index, up, page.items.size, columns)
        if (next == null) paged.stopsAtEnd(up) else true.also { paged.focus(next) }
    }
    ReportTop(page, paging) { ReportScroll(state) }
    val inFront = if (page.failedBefore) 1 else 0
    ReportIndexed(
        to = indexed,
        first = { (page.start + (state.firstVisibleItemIndex - inFront).coerceAtLeast(0)).let { it..<it + columns } },
        show = { state.scrollToItem(paged.indexOf(it) + inFront) },
        focus = paged::focus,
    )
    AlignedScrolling(state, pinned = true) { room ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(CasaSpace.medium, topCut = state::topCut, bottomCut = state::bottomCut)
                .then(paged.list()),
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = room.top,
                end = endOf(indexed != null),
                bottom = room.end(with(LocalDensity.current) { rowHeight.toDp() }),
            ),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        ) {
            if (page.failedBefore) {
                item(key = HEADER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = HEADER_KEY) { paged.Header() }
            }
            itemsIndexed(page.items, key = { _, item -> item.uri }, contentType = { _, _ -> CARD_TYPE }) { index, item ->
                val modifier = Modifier
                    .fillMaxWidth()
                    .then(paged.item(item))
                    .leadsUp(if (index < columns) paged.above(if (index < columns / 2 && index < page.items.lastIndex) tabsFocus else sortFocus) else null)
                    .stepsRows { up -> step(index, up) }
                if (item.mediaType == MediaType.GENRE) {
                    GenreTile(item, onClick = { paged.open(item) }, modifier = modifier)
                } else {
                    val url = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S256) }
                    MediaCard(item = item, artUrl = url, onClick = { paged.open(item) }, modifier = modifier)
                }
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
    tab: LibraryTab,
    indexed: IndexedList,
    baseUrl: String,
    paging: Paging,
    onItem: (MediaItem) -> Unit,
    trackActions: MediaActions,
    sortFocus: FocusRequester,
) {
    val page = tab.page
    val state = rememberLazyListState(initialFirstVisibleItemIndex = tab.openAt)
    val paged = rememberPagedItems(
        page = page,
        openAt = tab.openAt,
        visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } },
        lastVisible = { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 },
        onItem = onItem,
        paging = paging,
    )
    QualitiesInView(page.items, keyOf = { page.items[it].uri }, visibleKeys = { state.layoutInfo.visibleItemsInfo.map { it.key } })
    paged.StaysAtStart(first = { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, toStart = { state.requestScrollToItem(0) })
    ReportTop(page, paging) { ReportScroll(state) }
    val inFront = if (page.failedBefore) 1 else 0
    ReportIndexed(
        to = indexed,
        first = { (page.start + (state.firstVisibleItemIndex - inFront).coerceAtLeast(0)).let { it..it } },
        show = { state.scrollToItem(paged.indexOf(it) + inFront) },
        focus = paged::focus,
    )
    AlignedScrolling(state, pinned = true) { room ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(CasaSpace.small, topCut = state::topCut, bottomCut = state::bottomCut)
                .then(paged.list()),
            contentPadding = PaddingValues(
                start = CasaSpace.control,
                top = room.top,
                end = endOf(tab.indexed),
                bottom = room.end(ExpandableRowHeight),
            ),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            if (page.failedBefore) {
                item(key = HEADER_KEY, contentType = HEADER_KEY) { paged.Header() }
            }
            itemsIndexed(page.items, key = { _, track -> track.uri }, contentType = { _, _ -> "track" }) { index, track ->
                val url = remember(baseUrl, track) { artworkUrl(baseUrl, track.art, ArtSize.S160) }
                TrackRow(
                    track = track,
                    artUrl = url,
                    number = null,
                    onClick = { paged.open(track) },
                    actions = trackActions,
                    modifier = paged.item(track).leadsUp(if (index == 0) paged.above(sortFocus) else null),
                )
            }
            if (paged.showsFooter) {
                item(key = FOOTER_KEY, contentType = FOOTER_KEY) { paged.Footer() }
            }
        }
    }
}

/* A name on its own: few genres have a picture, and a grid of placeholders says nothing. */
@Composable
private fun GenreTile(genre: MediaItem, onClick: () -> Unit, modifier: Modifier) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.aspectRatio(GENRE_TILE_ASPECT).reportsFocus(genre),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.scale,
    ) {
        Text(
            text = genre.name,
            style = CasaType.body,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = CasaSpace.small),
        )
    }
}

@Composable
internal fun SkeletonGrid(shape: Shape, aspect: Float = 1f, named: Boolean = true) {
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
                repeat(LocalWindowLayout.current.libraryColumns) {
                    Column(modifier = Modifier.weight(1f)) {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(aspect).background(CasaTheme.colors.fill, shape))
                        if (named) Spacer(modifier = Modifier.height(CasaSpace.control))
                        if (named) Box(modifier = Modifier.fillMaxWidth(0.75f).height(CasaSpace.medium).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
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
            LibraryScreen(tab = tab, baseUrl = "", onSelect = {}, onOpen = {}, onLoadMore = {}, onLoadBefore = {}, onSort = {}, onSource = {}, onLikedOnly = {}, onJump = { null }, onToTop = {}, onItem = {}, trackActions = previewMediaActions)
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryArtistsPreview() = LibraryPreview(previewTab(LibraryKind.ARTISTS, previewCards(MediaType.ARTIST, 14)))

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryLettersPreview() = LibraryPreview(
    LibraryTab(
        LibraryKind.ARTISTS,
        PagedList.State(previewCards(MediaType.ARTIST, 14), offset = 134, start = 120, failedBefore = true),
        from = 122,
        letters = LetterIndex(listOf(LetterStart("A", 0), LetterStart("H", 122))),
    ),
)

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
private fun LibraryGenresPreview() = LibraryPreview(
    previewTab(LibraryKind.GENRES, listOf("Folk", "Harbour jazz", "Music for lighthouses and other tall buildings", "Pop", "Shanties").map { previewItem(MediaType.GENRE, it) }),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun LibraryReloadingPreview() =
    LibraryPreview(LibraryTab(LibraryKind.ALBUMS, PagedList.State(previewCards(MediaType.ALBUM, 14), endReached = true), SortOrder.RECENTLY_PLAYED, reloading = true))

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
