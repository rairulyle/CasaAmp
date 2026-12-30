package com.skullpluggery.casaamp.ui.tv.library

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.BrowsePlace
import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.library.EmptyItems
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ActionMenu
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.ExpandableRow
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.LocalEmptyItems
import com.skullpluggery.casaamp.ui.common.LocalProviderNames
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.MediaCard
import com.skullpluggery.casaamp.ui.common.PlayBlock
import com.skullpluggery.casaamp.ui.common.QualitiesInView
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.RowActions
import com.skullpluggery.casaamp.ui.common.RowChevron
import com.skullpluggery.casaamp.ui.common.RowText
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.SourceIcon
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.addToQueueAction
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.playNextAction
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewMediaActions
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.reportsFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.shuffleAction
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val FOOTER_KEY = "footer"
private const val PATH_SEPARATOR = " / "
/* As tall as one line of a caption is drawn. */
internal val pathLine = 17.sp
private val pathInTabsRow = 6.dp
private val pathUnderTabs = 4.dp
private val rowLeadSize = 48.dp
private val rowIconSize = 28.dp

class BrowseActions(
    val select: () -> Unit = {},
    val open: (MediaItem) -> Unit = {},
    val up: () -> Unit = {},
    val loadMore: () -> Unit = {},
    val playFolder: (MediaItem) -> Unit = {},
)

/* From the tabs and the bar Back does what it does on any other tab. */
internal fun backGoesUp(inFolder: Boolean, inContent: Boolean, touch: Boolean): Boolean = inFolder && (inContent || touch)

/* A line of the list: a folder or a track on its own, or as many cards as stand beside each other. */
internal data class BrowseLine(val items: List<MediaItem>, val cards: Boolean) {
    val key: String get() = items.first().uri
    val uris: List<String> get() = items.map { it.uri }
}

private val MediaItem.isCard get() = mediaType != MediaType.FOLDER && mediaType != MediaType.TRACK && mediaType != MediaType.PODCAST_EPISODE

internal fun browseLines(items: List<MediaItem>, columns: Int): List<BrowseLine> = items.fold(mutableListOf()) { lines, item ->
    val last = lines.lastOrNull()
    if (item.isCard && last != null && last.cards && last.items.size < columns) {
        lines[lines.lastIndex] = last.copy(items = last.items + item)
    } else {
        lines += BrowseLine(listOf(item), item.isCard)
    }
    lines
}

internal fun folderActions(
    folder: MediaItem,
    empty: EmptyItems,
    actions: MediaActions,
    play: (MediaItem) -> Unit,
    act: ((MediaItem) -> Unit) -> () -> Unit = { action -> { action(folder) } },
): List<RowAction> =
    if (!folder.isPlayable || empty.contentsOf(folder) == Contents.NONE) {
        emptyList()
    } else {
        listOf(
            RowAction(Icons.Rounded.PlayArrow, R.string.action_play, act(play)),
            playNextAction(act(actions.playNext)),
            addToQueueAction(act(actions.addToQueue)),
            shuffleAction(act(actions.shuffle)),
        )
    }

/* What the path moves its list down by. Where the row of tabs is taller than its tabs, the path begins in what is left
   under them: a card with its two lines of text then still ends above the screen's bottom, also with large text. */
internal fun browsePathRoom(line: Dp, tabsLeaveRoom: Boolean): Dp = if (tabsLeaveRoom) line - pathInTabsRow else line + pathUnderTabs

/* Its room is kept where the providers are listed too, so nothing moves on the way into a folder and back. */
@Composable
private fun BrowsePath(names: List<String>) {
    val room = with(LocalDensity.current) { browsePathRoom(pathLine.toDp(), tabsLeaveRoom = !LocalWindowLayout.current.chipsBelowTabs) }
    Box(modifier = Modifier.fillMaxWidth().height(room)) {
        if (names.isEmpty()) return@Box
        Text(
            text = names.joinToString(PATH_SEPARATOR),
            style = CasaType.caption,
            color = CasaTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis,
            modifier = Modifier.align(Alignment.BottomStart).wrapContentHeight(Alignment.Bottom, unbounded = true).padding(horizontal = CasaSpace.control),
        )
    }
}

internal enum class BrowsePhase { Loading, Listed, Empty, Failed }

/* What shows is replaced only when one of these changes; another page only adds to the list. */
internal data class BrowseStep(val visit: Int, val phase: BrowsePhase)

internal val BrowsePlace.step: BrowseStep
    get() = BrowseStep(
        visit,
        when {
            page.items.isNotEmpty() -> BrowsePhase.Listed
            page.failed -> BrowsePhase.Failed
            page.endReached -> BrowsePhase.Empty
            else -> BrowsePhase.Loading
        },
    )

internal enum class FocusKeeper { Content, Holder }

/* Who has the focus that is in the folder. The holder takes it from a row before that row goes, and has it until what
   replaces the row can take it. */
internal fun focusKeeper(shown: BrowseStep, next: BrowseStep): FocusKeeper =
    if (shown == next && (shown.phase == BrowsePhase.Listed || shown.phase == BrowsePhase.Failed)) FocusKeeper.Content else FocusKeeper.Holder

private class LastPlace(var place: BrowsePlace)

/* Removing what has focus sends it to the first thing on the screen, the compact player. So what is left stays for the one
   frame in which the holder, which fills the list's place and is never removed, takes focus from it. */
@Composable
internal fun BrowseContent(
    place: BrowsePlace,
    states: SaveableStateHolder,
    baseUrl: String,
    actions: BrowseActions,
    itemActions: MediaActions,
    onItem: (MediaItem) -> Unit,
    tabsFocus: FocusRequester,
) {
    var shownStep by remember { mutableStateOf(place.step) }
    val last = remember { LastPlace(place) }
    if (place.step == shownStep) last.place = place
    val shown = last.place
    val touch by rememberUpdatedState(byTouch())
    val holderFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    var focusInside by remember { mutableStateOf(false) }
    var holderFocused by remember { mutableStateOf(false) }
    val keeper = focusKeeper(shownStep, place.step)
    LaunchedEffect(place.step) {
        if (shownStep != place.step && focusInside && !touch) holderFocus.tryRequestFocus()
        shownStep = place.step
    }
    LaunchedEffect(shownStep, keeper) {
        if (keeper == FocusKeeper.Content && holderFocused) contentFocus.requestOnceLaidOut(isWanted = { holderFocused })
    }
    Column(modifier = Modifier.fillMaxSize().onFocusChanged { focusInside = it.hasFocus }) {
        BrowsePath(shown.names)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(holderFocus)
                    .onFocusChanged { holderFocused = it.isFocused }
                    .focusProperties {
                        /* Never false while it has focus, which would drop it. */
                        canFocus = keeper == FocusKeeper.Holder || holderFocused
                        up = tabsFocus
                        left = FocusRequester.Cancel
                        right = FocusRequester.Cancel
                    }
                    .focusable(),
            )
            Box(modifier = Modifier.fillMaxSize().focusRequester(contentFocus).focusGroup()) {
                states.SaveableStateProvider("browse/${shown.visit}/${shown.names}") {
                    when (shown.step.phase) {
                        BrowsePhase.Listed -> BrowseList(shown.page, baseUrl, actions, itemActions, onItem, tabsFocus)
                        BrowsePhase.Failed -> ScreenMessage(stringResource(R.string.library_failed)) {
                            CasaPill(text = stringResource(R.string.action_retry), onClick = actions.loadMore)
                        }
                        BrowsePhase.Empty -> ScreenMessage(stringResource(R.string.browse_empty))
                        BrowsePhase.Loading -> SkeletonTrackRows(modifier = Modifier.padding(CasaSpace.control))
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseList(
    page: PagedList.State<MediaItem>,
    baseUrl: String,
    actions: BrowseActions,
    itemActions: MediaActions,
    onItem: (MediaItem) -> Unit,
    tabsFocus: FocusRequester,
) {
    val state = rememberLazyListState()
    val columns = LocalWindowLayout.current.libraryColumns
    val lines = remember(page.items, columns) { browseLines(page.items, columns) }
    /* Cards need the room their grid gives them, and an item cut by the screen's edge fades whole: none is taller than its cards. */
    val spacing = if (lines.any { it.cards }) CasaSpace.medium else CasaSpace.small
    val paged = rememberPagedItems(
        page = page,
        openAt = 0,
        visibleKeys = { emptyList() },
        lastVisible = { lines.take((state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1) + 1).sumOf { it.items.size } },
        onItem = { if (it.mediaType == MediaType.FOLDER) actions.open(it) else onItem(it) },
        paging = Paging(more = actions.loadMore, before = {}, toTop = {}),
    )
    QualitiesInView(page.items, keyOf = { page.items[it].uri }, visibleKeys = { state.layoutInfo.visibleItemsInfo.flatMap { lines.getOrNull(it.index)?.uris.orEmpty() } })
    ReportScroll(state)
    AlignedScrolling(state, pinned = true) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(spacing, state::bottomCut)
                .then(paged.list()),
            contentPadding = PaddingValues(start = CasaSpace.control, top = ScrollRoom, end = CasaSpace.control, bottom = endRoom(ExpandableRowHeight)),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(lines, key = { _, line -> line.key }, contentType = { _, line -> line.cards }) { index, line ->
                val top = tabsFocus.takeIf { index == 0 }
                val item = line.items.first()
                when {
                    line.cards -> CardLine(line.items, columns, baseUrl, paged, top)
                    item.mediaType == MediaType.FOLDER ->
                        FolderRow(item, onOpen = { paged.open(item) }, itemActions, actions.playFolder, modifier = paged.item(item).groupLeadsUp(top))
                    else -> TrackRow(
                        track = item,
                        artUrl = remember(baseUrl, item) { artworkUrl(baseUrl, item.art, ArtSize.S160) },
                        number = null,
                        onClick = { paged.open(item) },
                        actions = itemActions,
                        modifier = paged.item(item).groupLeadsUp(top),
                        secondLine = item.byline,
                    )
                }
            }
            if (paged.showsFooter) {
                item(key = FOOTER_KEY, contentType = FOOTER_KEY) { paged.Footer() }
            }
        }
    }
}

/* As wide apart as Library's grid. */
@Composable
private fun CardLine(cards: List<MediaItem>, columns: Int, baseUrl: String, paged: PagedItems, top: FocusRequester?) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        cards.forEach { card ->
            MediaCard(
                item = card,
                artUrl = remember(baseUrl, card) { artworkUrl(baseUrl, card.art, ArtSize.S256) },
                onClick = { paged.open(card) },
                modifier = Modifier.weight(1f).then(paged.item(card)).leadsUp(top),
            )
        }
        repeat(columns - cards.size) { Spacer(modifier = Modifier.weight(1f)) }
    }
}

/* A folder with something to play has its actions where a track has them; OK opens it all the same. */
@Composable
private fun FolderRow(folder: MediaItem, onOpen: () -> Unit, actions: MediaActions, play: (MediaItem) -> Unit, modifier: Modifier) {
    val rowFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    var actionsOpen by remember { mutableStateOf(false) }
    val playBlock = remember { PlayBlock() }
    val inMenu = folderActions(folder, LocalEmptyItems.current, actions, play)
    val inRow = folderActions(folder, LocalEmptyItems.current, actions, play) { action ->
        {
            action(folder)
            playBlock.start()
            rowFocus.requestFocus()
        }
    }
    ExpandableRow(
        expanded = actionsOpen,
        onExpandedChange = { actionsOpen = it },
        canExpand = inRow.isNotEmpty(),
        onClick = { playBlock.unlessBlocked(onOpen) },
        rowFocus = rowFocus,
        firstActionFocus = firstActionFocus,
        modifier = modifier.reportsFocus(folder),
        menu = { close ->
            ActionMenu(inMenu) {
                playBlock.start()
                close()
            }
        },
        actions = { RowActions(actions = inRow, firstFocus = firstActionFocus, rowFocus = rowFocus) },
    ) { focused ->
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(rowLeadSize), contentAlignment = Alignment.Center) {
                val source = LocalProviderNames.current.browsedSource(folder)
                if (source == null) {
                    Icon(imageVector = Icons.Rounded.Folder, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(rowIconSize))
                } else {
                    SourceIcon(source = source, size = rowIconSize, color = CasaTheme.colors.textSecondary)
                }
            }
            RowText(tier = null, focused = focused, title = folder.name, details = "", modifier = Modifier.weight(1f))
            if (inRow.isNotEmpty()) RowChevron(visible = focused)
        }
    }
}

private fun previewFolder(name: String, playable: Boolean = false) = previewItem(MediaType.FOLDER, name).copy(isPlayable = playable)

@Composable
private fun BrowsePreview(place: BrowsePlace) {
    CasaAmpTheme {
        Box(modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            BrowseContent(place, rememberSaveableStateHolder(), baseUrl = "", BrowseActions(), previewMediaActions, onItem = {}, tabsFocus = remember { FocusRequester() })
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun BrowseFolderPreview() = BrowsePreview(
    BrowsePlace(
        visit = 1,
        names = listOf("Shelf Files", "Northern Coast"),
        page = PagedList.State(
            listOf(previewFolder("Harbour Sessions", playable = true), previewFolder("Field Recordings")) + previewTracks.take(1) +
                (1..8).map { previewItem(MediaType.ALBUM, "Quiet Hours $it", "The Example Band") },
            endReached = true,
        ),
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun BrowseEmptyPreview() = BrowsePreview(BrowsePlace(visit = 1, names = listOf("Shelf Files", "Empty Crate")))
