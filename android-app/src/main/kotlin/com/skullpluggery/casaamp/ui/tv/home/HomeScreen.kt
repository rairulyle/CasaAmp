package com.skullpluggery.casaamp.ui.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.HomeHero
import com.skullpluggery.casaamp.core.playback.homeHeroOf
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CardPlace
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.ShelfLink
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.bleedToBottom
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.heroShelves
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.remembersFocus
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.frame.HeroInViewEffect
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroActions
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroBackground
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroItem
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.NoHeroEffect
import com.skullpluggery.casaamp.ui.tv.frame.SuggestedItemEffect
import com.skullpluggery.casaamp.ui.tv.frame.playerRoom
import com.skullpluggery.casaamp.ui.tv.frame.rememberHomeHeroPlace
import com.skullpluggery.casaamp.ui.tv.frame.roomUnderPlayer
import com.skullpluggery.casaamp.ui.tv.item.Playing

private const val SKELETON_SHELVES = 3
private const val TOP_ARTISTS_KEY = "top_artists"
private const val HERO_KEY = "hero"
private const val EMPTY_KEY = "empty"
private val shelfSpacing = CasaSpace.small

private val HomeRow.key get() = "$provider/$itemId"

/* What focus memory knows the title of the shelf `key` by. */
private fun titleKey(key: String) = "title:$key"

/* `onTitle` opens what the shelf shows a part of. */
private class Shelf(val key: String, val title: String, val items: Loadable<List<MediaItem>>, val onTitle: (() -> Unit)?) {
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
        ScreenMessage(stringResource(R.string.home_empty))
    } else {
        Shelves(shown, baseUrl, onItem, hero)
    }
}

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
    val shelves = rows.map { shelf ->
        Shelf(shelf.row.key, shelf.row.name, shelf.items, onTitle = if (shelf.hasMore) ({ onRow(shelf.row) }) else null)
    }
    val listened = Shelf(TOP_ARTISTS_KEY, stringResource(R.string.home_top_artists), Loadable.Ready(topArtists), onStats).takeIf { topArtists.isNotEmpty() }
    return shelves + listOfNotNull(listened)
}

@Composable
private fun Shelves(shelves: List<Shelf>, baseUrl: String, onItem: (MediaItem) -> Unit, hero: OwnHero) {
    val frame = LocalFrame.current
    val memory = rememberFocusMemory()
    val restoreKey = memory.savedKey { key -> key == HERO_KEY || shelves.any { it.has(key) } }
    val state = rememberLazyListState()
    val shelfHeight by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull()?.size ?: 0 } }
    val pages = hero.shows?.pages.orEmpty()
    val (place, page) = rememberHomeHeroPlace(state, pages)
    val layout = LocalWindowLayout.current
    val overPlayer = layout.bars == BarArrangement.TWO_AT_BOTTOM
    val roomForPlayer = with(LocalDensity.current) { playerRoom(layout).toPx() }
    val covered = { if (overPlayer) frame.playerRisen * roomForPlayer else 0f }
    if (hero.shows == null) NoHeroEffect() else HeroInViewEffect(place, page)
    SuggestedItemEffect(pages.getOrNull(page), hero.focused)
    ReportScroll(state)
    Box(modifier = Modifier.fillMaxSize()) {
        hero.shows?.let { HomeHeroBackground(it, hero.playing, baseUrl, place, page, hero.focused) }
        Box(modifier = if (overPlayer) Modifier.bleedToBottom(roomUnderPlayer(layout, frame.bottomBarHeight)) else Modifier) {
            AlignedScrolling(state, pinned = true) { endRoom ->
                LazyColumn(
                    state = state,
                    modifier = Modifier
                        .bleedToEnd(LocalWindowLayout.current.edges.end)
                        .fillMaxSize()
                        .scrollEdges(shelfSpacing, bottomCut = { state.bottomCut(covered()) }, covered = covered)
                        .remembersFocus(memory, restoreKey.takeUnless { entersFirstRow() }),
                    contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(with(LocalDensity.current) { shelfHeight.toDp() }) + if (overPlayer) playerRoom(layout) else 0.dp),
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
                                rowModifier = memory.child(shelf.key, restoreKey),
                                place = CardPlace.HOME,
                            )
                        } else {
                            SkeletonShelf(title = shelf.title.takeIf { it.isNotEmpty() })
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
            HomeScreen(rows = rows, topArtists = emptyList(), baseUrl = "", onItem = {}, onRow = {}, onStats = {}, onRetry = {}, hero = previewHero(rows))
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
