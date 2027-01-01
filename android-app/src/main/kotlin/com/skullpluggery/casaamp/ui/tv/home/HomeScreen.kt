package com.skullpluggery.casaamp.ui.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.HomeHero
import com.skullpluggery.casaamp.core.playback.homeHeroOf
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.Follows
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.RowAction
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ShelfLink
import com.skullpluggery.casaamp.ui.common.ShelfMenu
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.heroShelves
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.rememberArtistDayLine
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.topCut
import com.skullpluggery.casaamp.ui.tv.frame.HeroInViewEffect
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroActions
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroBackground
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroItem
import com.skullpluggery.casaamp.ui.tv.frame.NoHeroEffect
import com.skullpluggery.casaamp.ui.tv.frame.SuggestedItemEffect
import com.skullpluggery.casaamp.ui.tv.frame.rememberHomeHeroPlace
import com.skullpluggery.casaamp.ui.tv.frame.topCutUnderHero
import com.skullpluggery.casaamp.ui.tv.item.Playing

private const val SKELETON_SHELVES = 3
private const val TOP_ARTISTS_KEY = "top_artists"
private const val HERO_KEY = "hero"
private const val EMPTY_KEY = "empty"
private const val CUSTOMIZE_KEY = "customize"
private val shelfSpacing = CasaSpace.small

private val HomeRow.key get() = "$provider/$itemId"

/* What focus memory knows the title of the shelf `key` by. */
private fun titleKey(key: String) = "title:$key"

/* Hides one of Home's rows, or opens their panel, for one whose id is `rename` right on its name. Both take the ids of rows. */
class HomeRowsEditing(val hide: (id: String) -> Unit, val open: (returnTo: FocusRequester?, rename: String?) -> Unit)

/* `onTitle` opens what the shelf shows a part of. `rowId` is null for what is not one of the server's rows. */
private class Shelf(val key: String, val title: String, val items: Loadable<List<MediaItem>>, val onTitle: (() -> Unit)?, val secondLine: ((MediaItem) -> String)? = null, val rowId: String? = null) {
    val type get() = if (items is Loadable.Ready) "shelf" else "skeleton"

    fun has(focusKey: String) = items is Loadable.Ready && (focusKey == key || onTitle != null && focusKey == titleKey(key))
}

/* While it is not known which shelves there are. */
private val awaitedShelves = List(SKELETON_SHELVES) { Shelf("awaited$it", "", Loadable.Loading, onTitle = null) }

/* What Home's hero shows (null for no hero), whether it has to say that the music is not heard here, where the music is, and
   what draws and does it. */
class OwnHero(val shows: HomeHero?, val silentHere: Boolean, val playing: Playing, val focused: FocusedItem, val actions: HomeHeroActions)

@Composable
fun HomeScreen(
    rows: Loadable<List<HomeShelf>>,
    topArtists: List<MediaItem>,
    baseUrl: String,
    onItem: (MediaItem) -> Unit,
    onRow: (HomeRow) -> Unit,
    onStats: () -> Unit,
    editRows: HomeRowsEditing,
    onRetry: () -> Unit,
    hero: OwnHero,
) {
    if (rows == Loadable.Failed) {
        NoHeroEffect()
        return ScreenMessage(stringResource(R.string.home_failed)) {
            CasaPill(text = stringResource(R.string.action_retry), onClick = onRetry)
        }
    }
    val shown = if (rows is Loadable.Ready) shelvesOf(rows.value, topArtists, onRow, onStats) else awaitedShelves
    if (shown.isEmpty() && hero.shows == null) {
        NoHeroEffect()
        ScreenMessage(stringResource(R.string.home_empty)) { CustomizeHome({ editRows.open(it, null) }) }
    } else {
        Shelves(shown, baseUrl, onItem, editRows.takeIf { rows is Loadable.Ready }, hero)
    }
}

@Composable
private fun CustomizeHome(onOpen: (FocusRequester) -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    CasaPill(
        text = stringResource(R.string.home_customize),
        onClick = { onOpen(focus) },
        icon = AppIcons.Reorder,
        modifier = modifier.focusRequester(focus).heightIn(min = if (LocalWindowLayout.current.television) Dp.Unspecified else TouchTarget),
    )
}

/* The page keeps its focus under the panel. */
private fun menuOf(rowId: String?, editRows: HomeRowsEditing) = ShelfMenu(
    label = R.string.home_row_edit,
    actions = listOfNotNull(
        rowId?.let { RowAction(AppIcons.Remove, R.string.home_rows_hide, onClick = { editRows.hide(it) }) },
        rowId?.let { RowAction(AppIcons.Rename, R.string.home_rows_rename, onClick = { editRows.open(null, it) }) },
        RowAction(AppIcons.Reorder, R.string.home_rows_edit, onClick = { editRows.open(null, null) }),
    ),
)

/* Focus comes back to the hero from what it opened. */
private fun HomeHeroActions.leaving(left: () -> Unit) = HomeHeroActions(
    openPlaying = {
        left()
        openPlaying()
    },
    playPause = playPause,
    open = {
        left()
        open(it)
    },
    play = play,
)

@Composable
private fun shelvesOf(rows: List<HomeShelf>, topArtists: List<MediaItem>, onRow: (HomeRow) -> Unit, onStats: () -> Unit): List<Shelf> {
    val dayLine = rememberArtistDayLine()
    val shelves = rows.map { shelf ->
        Shelf(shelf.row.key, shelf.row.name, shelf.items, onTitle = if (shelf.hasMore) ({ onRow(shelf.row) }) else null, secondLine = dayLine.takeIf { shelf.row.isTimeline }, rowId = shelf.row.id)
    }
    val listened = Shelf(TOP_ARTISTS_KEY, stringResource(R.string.home_top_artists), Loadable.Ready(topArtists), onStats).takeIf { topArtists.isNotEmpty() }
    return shelves + listOfNotNull(listened)
}

@Composable
private fun Shelves(shelves: List<Shelf>, baseUrl: String, onItem: (MediaItem) -> Unit, editRows: HomeRowsEditing?, hero: OwnHero) {
    val memory = rememberFocusMemory()
    val awaited = shelves.any { it.items !is Loadable.Ready }
    memory.Follows(if (awaited) emptyList() else listOf(HERO_KEY) + shelves.flatMap { shelf -> listOf(shelf.key, titleKey(shelf.key)).filter(shelf::has) } + CUSTOMIZE_KEY)
    val restoreKey = memory.savedKey { key -> key == HERO_KEY || key == CUSTOMIZE_KEY && editRows != null || shelves.any { it.has(key) } }
    val state = rememberLazyListState()
    /* The last shelf stays in view over the button at the end. */
    val endHeight by remember(state) { derivedStateOf { state.layoutInfo.run { visibleItemsInfo.takeLast(if (visibleItemsInfo.lastOrNull()?.key == CUSTOMIZE_KEY) 2 else 1).run { sumOf { it.size } + (size - 1).coerceAtLeast(0) * mainAxisItemSpacing } } } }
    val pages = hero.shows?.pages.orEmpty()
    val (place, page) = rememberHomeHeroPlace(state, pages)
    if (hero.shows == null) NoHeroEffect() else HeroInViewEffect(place, page)
    SuggestedItemEffect(pages.getOrNull(page), hero.focused)
    ReportScroll(state)
    Box(modifier = Modifier.fillMaxSize()) {
        hero.shows?.let { HomeHeroBackground(it, hero.playing, baseUrl, place, page, hero.focused) }
        AlignedScrolling(state, pinned = true, underTopBar = true) { room ->
            LazyColumn(
                state = state,
                modifier = Modifier
                    .bleedToEnd(LocalWindowLayout.current.edges.end)
                    .fillMaxSize()
                    .scrollEdges(shelfSpacing, underTopBar = true, topCut = if (hero.shows != null) state::topCutUnderHero else state::topCut, bottomCut = state::bottomCut)
                    .remembersFocus(memory, restoreKey.takeUnless { entersFirstRow() }),
                contentPadding = PaddingValues(top = room.top, bottom = room.end(with(LocalDensity.current) { endHeight.toDp() })),
                verticalArrangement = Arrangement.spacedBy(shelfSpacing),
            ) {
                hero.shows?.let { shows ->
                    item(key = HERO_KEY, contentType = HERO_KEY) {
                        HomeHeroItem(shows, hero.silentHere, hero.playing, place, page, hero.actions.leaving { memory.opened(HERO_KEY) }, memory.child(HERO_KEY, restoreKey))
                    }
                }
                if (shelves.isEmpty()) {
                    item(key = EMPTY_KEY) { Text(text = stringResource(R.string.home_empty), style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(CasaSpace.control)) }
                }
                items(shelves, key = { it.key }, contentType = { it.type }) { shelf ->
                    if (shelf.items is Loadable.Ready) {
                        val titleKey = titleKey(shelf.key)
                        MediaShelf(
                            title = shelf.title,
                            items = shelf.items.value,
                            baseUrl = baseUrl,
                            onItem = { item ->
                                memory.opened(shelf.key)
                                onItem(item)
                            },
                            titleLink = shelf.onTitle?.let { open ->
                                ShelfLink(
                                    open = {
                                        memory.opened(titleKey)
                                        open()
                                    },
                                    takesFocusBack = { restoreKey == titleKey && !memory.holdsFocus },
                                    modifier = memory.child(titleKey, restoreKey, leftAs = shelf.key),
                                )
                            },
                            menu = editRows?.let { menuOf(shelf.rowId, it) },
                            rowModifier = memory.child(shelf.key, restoreKey),
                            secondLine = shelf.secondLine,
                        )
                    } else {
                        SkeletonShelf(title = shelf.title.takeIf { it.isNotEmpty() })
                    }
                }
                if (editRows != null) {
                    item(key = CUSTOMIZE_KEY, contentType = CUSTOMIZE_KEY) {
                        Box(modifier = Modifier.fillMaxWidth().padding(top = CasaSpace.large, bottom = CasaSpace.small, end = LocalWindowLayout.current.edges.end), contentAlignment = Alignment.Center) {
                            CustomizeHome(
                                onOpen = { focus ->
                                    memory.opened(CUSTOMIZE_KEY)
                                    editRows.open(focus, null)
                                },
                                modifier = memory.child(CUSTOMIZE_KEY, restoreKey),
                            )
                        }
                    }
                }
            }
        }
    }
}

private val previewRows = listOf("Recently played", "Recently added albums", "Random artists").map {
    HomeRow(itemId = it, provider = "recommendations", name = it, subtitle = null)
}

@Composable
private fun previewHero(rows: Loadable<List<HomeShelf>>): OwnHero {
    val scope = rememberCoroutineScope()
    val focused = remember { FocusedItem(scope, artUrl = { _, _ -> null }, firstTrackArt = { null }) }
    return OwnHero(homeHeroOf(null, heroShelves(rows)), silentHere = false, playing = Playing(), focused = focused, actions = HomeHeroActions({}, {}, {}, {}))
}

@Composable
private fun HomePreview(rows: Loadable<List<HomeShelf>>) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            HomeScreen(rows = rows, topArtists = emptyList(), baseUrl = "", onItem = {}, onRow = {}, onStats = {}, editRows = HomeRowsEditing({}, { _, _ -> }), onRetry = {}, hero = previewHero(rows))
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
