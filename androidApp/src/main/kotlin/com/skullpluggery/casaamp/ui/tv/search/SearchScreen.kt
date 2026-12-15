package com.skullpluggery.casaamp.ui.tv.search

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SearchAnswer
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.rememberShelfFocusMemory
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import kotlinx.coroutines.launch

private val fieldMaxWidth = 720.dp
private val searchCardWidth = 128.dp
private val shelfSpacing = CasaSpace.small
private const val SKELETON_SHELVES = 2
private const val STALE_ALPHA = 0.4f
private const val FIELD_KEY = "field"
private const val MESSAGE_KEY = "message"

private enum class SearchArea { Field, Results }

private data class Shelf(val key: String, @StringRes val title: Int, val items: List<MediaItem>)

// Keys carry the query so a new search starts every shelf at its first card.
private fun SearchAnswer.shelves(): List<Shelf> = listOf(
    Shelf("artists/$query", R.string.search_artists, results.artists),
    Shelf("albums/$query", R.string.search_albums, results.albums),
    Shelf("tracks/$query", R.string.search_tracks, results.tracks),
    Shelf("playlists/$query", R.string.search_playlists, results.playlists),
    Shelf("radio/$query", R.string.search_radio, results.radio),
).filter { it.items.isNotEmpty() }

@Composable
private fun rememberShown(results: Loadable<SearchAnswer>?): SearchAnswer? {
    var shown by remember { mutableStateOf<SearchAnswer?>(null) }
    when (results) {
        is Loadable.Ready -> shown = results.value
        null -> shown = null
        Loadable.Loading, Loadable.Failed -> Unit
    }
    return shown
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    query: TextFieldState,
    results: Loadable<SearchAnswer>?,
    baseUrl: String,
    onItem: (MediaItem) -> Unit,
    onSearchNow: () -> Unit,
    onRetry: () -> Unit,
) {
    var lastArea by rememberSaveable { mutableStateOf(SearchArea.Field) }
    var fieldFocused by remember { mutableStateOf(false) }
    var screenFocused by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val memory = rememberShelfFocusMemory()
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val shown = rememberShown(results)
    val shelves = remember(shown) { shown?.shelves().orEmpty() }
    val stale = results == Loadable.Loading
    val shelvesFocusable = shelves.isNotEmpty() && results is Loadable.Ready
    val canLeaveFieldDown = shelvesFocusable || results == Loadable.Failed
    val restoreShelf = memory.restoreTarget(if (shelvesFocusable) shelves.map { it.key } else emptyList())
    val alpha by animateFloatAsState(if (stale) STALE_ALPHA else 1f, label = "staleResults")
    val shelfHeight by remember(state) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull { it.key != FIELD_KEY }?.size ?: 0 }
    }
    // The field is the list's first item, so it has to be scrolled back into the list before it can take focus.
    val focusField: () -> Unit = {
        scope.launch {
            state.animateScrollToItem(0)
            fieldFocus.requestFocus()
        }
    }
    BackHandler(enabled = screenFocused && !fieldFocused, onBack = focusField)

    AlignedScrolling(state) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(CasaSpace.edgeHorizontal)
                .fillMaxSize()
                .scrollEdges(shelfSpacing, state::bottomCut)
                .onFocusChanged {
                    screenFocused = it.hasFocus
                    if (!it.hasFocus) memory.left()
                }
                .focusRestorer(restoreShelf?.takeIf { lastArea == SearchArea.Results } ?: fieldFocus)
                .focusGroup(),
            contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(with(LocalDensity.current) { shelfHeight.toDp() })),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            item(key = FIELD_KEY, contentType = FIELD_KEY) {
                CasaTextField(
                    state = query,
                    focusRequester = fieldFocus,
                    placeholder = stringResource(R.string.search_placeholder),
                    leadingIcon = Icons.Rounded.Search,
                    imeAction = ImeAction.Search,
                    onImeAction = onSearchNow,
                    modifier = Modifier
                        .padding(start = CasaSpace.control, end = CasaSpace.control, bottom = CasaSpace.medium)
                        .widthIn(max = fieldMaxWidth)
                        .fillMaxWidth()
                        .focusProperties {
                            down = if (canLeaveFieldDown) FocusRequester.Default else FocusRequester.Cancel
                            right = FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            fieldFocused = it.hasFocus
                            if (!it.hasFocus) return@onFocusChanged
                            lastArea = SearchArea.Field
                            memory.left()
                        },
                )
            }
            when {
                results == Loadable.Failed -> item(key = MESSAGE_KEY, contentType = MESSAGE_KEY) {
                    ScreenMessage(stringResource(R.string.search_failed)) {
                        CasaPill(
                            text = stringResource(R.string.action_retry),
                            onClick = {
                                focusField()
                                onRetry()
                            },
                        )
                    }
                }
                shelves.isNotEmpty() -> items(shelves, key = { it.key }, contentType = { "shelf" }) { shelf ->
                    MediaShelf(
                        title = stringResource(shelf.title),
                        items = shelf.items,
                        baseUrl = baseUrl,
                        onItem = { item ->
                            memory.opened(shelf.key)
                            onItem(item)
                        },
                        cardWidth = searchCardWidth,
                        modifier = memory.shelf(shelf.key)
                            .onFocusChanged { if (it.hasFocus) lastArea = SearchArea.Results }
                            .graphicsLayer { this.alpha = alpha }
                            .then(if (stale) Modifier.focusProperties { onEnter = { cancelFocusChange() } } else Modifier),
                    )
                }
                stale -> items(SKELETON_SHELVES, contentType = { "skeleton" }) {
                    SkeletonShelf(title = null, cardWidth = searchCardWidth)
                }
                shown != null -> item(key = MESSAGE_KEY, contentType = MESSAGE_KEY) {
                    ScreenMessage(stringResource(R.string.search_nothing_found, shown.query))
                }
                else -> item(key = MESSAGE_KEY, contentType = MESSAGE_KEY) {
                    ScreenMessage(stringResource(R.string.search_hint))
                }
            }
        }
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
private fun SearchPreview(text: String, results: Loadable<SearchAnswer>?) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
            SearchScreen(query = TextFieldState(text), results = results, baseUrl = "", onItem = {}, onSearchNow = {}, onRetry = {})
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
private fun SearchResultsPreview() = SearchPreview("quill", Loadable.Ready(SearchAnswer("quill", previewResults)))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchNothingFoundPreview() =
    SearchPreview("zzyzx", Loadable.Ready(SearchAnswer("zzyzx", SearchResults(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchFailedPreview() = SearchPreview("quill", Loadable.Failed)
