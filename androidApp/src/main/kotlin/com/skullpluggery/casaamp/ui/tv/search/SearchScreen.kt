package com.skullpluggery.casaamp.ui.tv.search

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import kotlinx.coroutines.launch

private val fieldMaxWidth = 720.dp
private val shelfSpacing = CasaSpace.small
private const val SKELETON_SHELVES = 2
private const val STALE_ALPHA = 0.4f

private enum class SearchArea { Field, Results }

private data class Shelf(val key: String, @StringRes val title: Int, val items: List<MediaItem>)

// Results stay on screen while the next search runs, with the query they answer.
private data class Shown(val query: String, val results: SearchResults)

// Keys carry the query so a new search starts every shelf at its first card.
private fun Shown.shelves(): List<Shelf> = listOf(
    Shelf("artists/$query", R.string.search_artists, results.artists),
    Shelf("albums/$query", R.string.search_albums, results.albums),
    Shelf("tracks/$query", R.string.search_tracks, results.tracks),
    Shelf("playlists/$query", R.string.search_playlists, results.playlists),
    Shelf("radio/$query", R.string.search_radio, results.radio),
).filter { it.items.isNotEmpty() }

private class FocusedShelf(var key: String? = null)

/* A reply only arrives while the field still holds the query it answers (typing cancels a search in
   flight), so the text read when results change is the query they are for. */
@Composable
private fun rememberShown(query: TextFieldState, results: Loadable<SearchResults>?): Shown? {
    var last by remember { mutableStateOf<Shown?>(null) }
    val shown = remember(results) {
        when (results) {
            is Loadable.Ready -> Shown(Snapshot.withoutReadObservation { query.text.toString().trim() }, results.value)
            null -> null
            Loadable.Loading, Loadable.Failed -> last
        }
    }
    SideEffect { last = shown }
    return shown
}

@Composable
fun SearchScreen(
    query: TextFieldState,
    results: Loadable<SearchResults>?,
    baseUrl: String,
    onItem: (MediaItem) -> Unit,
    onRetry: () -> Unit,
) {
    var lastArea by rememberSaveable { mutableStateOf(SearchArea.Field) }
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    var resultsFocused by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shown = rememberShown(query, results)
    val shelves = remember(shown) { shown?.shelves().orEmpty() }
    val canLeaveFieldDown = shelves.isNotEmpty() || results == Loadable.Failed
    BackHandler(enabled = resultsFocused) { fieldFocus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer(if (lastArea == SearchArea.Results && shelves.isNotEmpty()) resultsFocus else fieldFocus)
            .focusGroup(),
    ) {
        CasaTextField(
            state = query,
            focusRequester = fieldFocus,
            placeholder = stringResource(R.string.search_placeholder),
            leadingIcon = Icons.Rounded.Search,
            imeAction = ImeAction.Search,
            onImeAction = {},
            modifier = Modifier
                .padding(horizontal = CasaSpace.control, vertical = CasaSpace.small)
                .widthIn(max = fieldMaxWidth)
                .fillMaxWidth()
                .focusProperties { down = if (canLeaveFieldDown) FocusRequester.Default else FocusRequester.Cancel }
                .onFocusChanged {
                    if (!it.hasFocus) return@onFocusChanged
                    lastArea = SearchArea.Field
                    if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                        scope.launch { listState.animateScrollToItem(0) }
                    }
                },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = CasaSpace.medium)
                .onFocusChanged {
                    resultsFocused = it.hasFocus
                    if (it.hasFocus) lastArea = SearchArea.Results
                }
                .focusRequester(resultsFocus)
                .focusGroup(),
        ) {
            when {
                results == Loadable.Failed -> Message(stringResource(R.string.search_failed)) {
                    CasaPill(
                        text = stringResource(R.string.action_retry),
                        onClick = {
                            fieldFocus.requestFocus()
                            onRetry()
                        },
                    )
                }
                shelves.isNotEmpty() -> Shelves(shelves, baseUrl, onItem, listState, stale = results == Loadable.Loading)
                results == Loadable.Loading -> SkeletonShelves()
                shown != null -> Message(stringResource(R.string.search_nothing_found, shown.query))
                else -> Message(stringResource(R.string.search_hint))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelves(shelves: List<Shelf>, baseUrl: String, onItem: (MediaItem) -> Unit, state: LazyListState, stale: Boolean) {
    /* As on Home, the focused shelf is noted without state and becomes the restore target only when
       focus leaves the list or a card is opened. */
    var lastShelf by rememberSaveable { mutableStateOf<String?>(null) }
    val focused = remember { FocusedShelf() }
    val lastShelfFocus = remember { FocusRequester() }
    val restorer = if (shelves.any { it.key == lastShelf }) Modifier.focusRestorer(lastShelfFocus) else Modifier.focusRestorer()
    val alpha by animateFloatAsState(if (stale) STALE_ALPHA else 1f, label = "staleResults")
    val shelfHeight by remember(state) { derivedStateOf { state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0 } }
    AlignedScrolling(state) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(CasaSpace.edgeHorizontal)
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha }
                .scrollEdges(shelfSpacing, state::bottomCut)
                .onFocusChanged { if (!it.hasFocus) focused.key?.let { lastShelf = it } }
                .then(restorer)
                .focusGroup(),
            contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(with(LocalDensity.current) { shelfHeight.toDp() })),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            items(shelves, key = { it.key }, contentType = { "shelf" }) { shelf ->
                MediaShelf(
                    title = stringResource(shelf.title),
                    items = shelf.items,
                    baseUrl = baseUrl,
                    onItem = { item ->
                        lastShelf = shelf.key
                        onItem(item)
                    },
                    modifier = Modifier
                        .onFocusChanged { if (it.hasFocus) focused.key = shelf.key }
                        .then(if (shelf.key == lastShelf) Modifier.focusRequester(lastShelfFocus) else Modifier),
                )
            }
        }
    }
}

@Composable
private fun SkeletonShelves() {
    Column(
        modifier = Modifier.bleedToEnd(CasaSpace.edgeHorizontal).fillMaxSize().padding(top = ScrollRoom),
        verticalArrangement = Arrangement.spacedBy(shelfSpacing),
    ) {
        repeat(SKELETON_SHELVES) { SkeletonShelf(title = null) }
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

private val previewResults = SearchResults(
    artists = listOf(previewItem(MediaType.ARTIST, "Quill & Harbour"), previewItem(MediaType.ARTIST, "The Quillmakers")),
    albums = listOf(previewItem(MediaType.ALBUM, "Quiet Quill", "Quill & Harbour"), previewItem(MediaType.ALBUM, "Quillwork", "The Quillmakers", 1998)),
    tracks = listOf(previewItem(MediaType.TRACK, "Quill Song", "Quill & Harbour")),
    playlists = emptyList(),
    radio = listOf(previewItem(MediaType.RADIO, "Quill FM")),
)

@Composable
private fun SearchPreview(text: String, results: Loadable<SearchResults>?) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
            SearchScreen(query = TextFieldState(text), results = results, baseUrl = "", onItem = {}, onRetry = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchEmptyPreview() = SearchPreview("", null)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchLoadingPreview() = SearchPreview("quill", Loadable.Loading)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchResultsPreview() = SearchPreview("quill", Loadable.Ready(previewResults))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchNothingFoundPreview() = SearchPreview("zzyzx", Loadable.Ready(SearchResults(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchFailedPreview() = SearchPreview("quill", Loadable.Failed)
