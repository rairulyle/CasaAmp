package com.skullpluggery.casaamp.ui.tv.search

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ReportScroll
import com.skullpluggery.casaamp.ui.common.ScreenMessage
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SearchAnswer
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.SourceButton
import com.skullpluggery.casaamp.ui.common.VoiceButton
import com.skullpluggery.casaamp.ui.common.VoiceInput
import com.skullpluggery.casaamp.ui.common.bleedToEnd
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.entersFirstRow
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewSourceOptions
import com.skullpluggery.casaamp.ui.common.rememberFocusMemory
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val fieldMaxWidth = 704.dp
private val recentMaxWidth = 360.dp
private val searchCardWidth = 116.dp
private val shelfSpacing = CasaSpace.small
private const val SKELETON_SHELVES = 2
private const val STALE_ALPHA = 0.4f
private const val FIELD_KEY = "field"
private const val MESSAGE_KEY = "message"
private const val RECENT_KEY = "recent"

/* The list reaches the screen's end for its shelves; what does not scroll sideways stops at the margin. */
@Composable
private fun Modifier.insideEdges(): Modifier =
    padding(start = CasaSpace.control, end = LocalWindowLayout.current.edges.end + CasaSpace.control)

private enum class SearchArea { Field, Results }

private data class Shelf(val key: String, @StringRes val title: Int, val items: List<MediaItem>)

// Keys carry the query and its source so a new search starts every shelf at its first card.
private fun SearchAnswer.shelves(): List<Shelf> = listOf(
    Shelf("artists/$sourceKey/$query", R.string.search_artists, results.artists),
    Shelf("albums/$sourceKey/$query", R.string.search_albums, results.albums),
    Shelf("tracks/$sourceKey/$query", R.string.search_tracks, results.tracks),
    Shelf("playlists/$sourceKey/$query", R.string.search_playlists, results.playlists),
    Shelf("radio/$sourceKey/$query", R.string.search_radio, results.radio),
    Shelf("audiobooks/$sourceKey/$query", R.string.library_tab_audiobooks, results.audiobooks),
    Shelf("podcasts/$sourceKey/$query", R.string.library_tab_podcasts, results.podcasts),
).filter { it.items.isNotEmpty() }

@Composable
fun SearchScreen(
    query: TextFieldState,
    results: Loadable<SearchAnswer>?,
    shown: SearchAnswer?,
    recent: List<String>,
    source: SourceChoice,
    baseUrl: String,
    voice: VoiceInput,
    request: SearchRequest?,
    onRequestTaken: () -> Unit,
    onItem: (MediaItem) -> Unit,
    onSearchFor: (String) -> Unit,
    onSource: (String?) -> Unit,
    onClearRecent: () -> Unit,
    onSearchNow: () -> Unit,
    onRetry: () -> Unit,
) {
    var lastArea by rememberSaveable { mutableStateOf(SearchArea.Field) }
    val fieldFocus = remember { FocusRequester() }
    val memory = rememberFocusMemory()
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val answer = if (results == null) null else (results as? Loadable.Ready)?.value ?: shown
    val shelves = remember(answer) { answer?.shelves().orEmpty() }
    val stale = results == Loadable.Loading
    val shelvesFocusable = shelves.isNotEmpty() && results is Loadable.Ready
    val restoreKey = memory.savedKey { key -> shelvesFocusable && shelves.any { it.key == key } }
    val alpha by animateFloatAsState(if (stale) STALE_ALPHA else 1f, label = "staleResults")
    val shelfHeight by remember(state) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.lastOrNull { it.key != FIELD_KEY }?.size ?: 0 }
    }
    // The field is the list's first item, so it has to be scrolled back into the list before it can take focus.
    val focusField: () -> Unit = {
        scope.launch {
            state.animateScrollToItem(0)
            fieldFocus.tryRequestFocus()
        }
    }
    val touch = byTouch()
    val window = LocalWindowInfo.current
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        // Focus given before the window has focus (a menu still closing) is replaced by the default focus when it gets it.
        snapshotFlow { window.isWindowFocused }.first { it }
        onRequestTaken()
        focusField()
        when (request) {
            SearchRequest.Field -> Unit
            SearchRequest.Voice -> voice.start()
            is SearchRequest.Text -> onSearchFor(request.query)
        }
    }
    ReportScroll(state)

    AlignedScrolling(state) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .bleedToEnd(LocalWindowLayout.current.edges.end)
                .fillMaxSize()
                .scrollEdges(shelfSpacing, state::bottomCut)
                .onFocusChanged { if (!it.hasFocus) memory.left() }
                .focusRestorer(memory.restorer(restoreKey.takeIf { lastArea == SearchArea.Results && !entersFirstRow() }, fieldFocus))
                .focusGroup(),
            contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(with(LocalDensity.current) { shelfHeight.toDp() })),
            verticalArrangement = Arrangement.spacedBy(shelfSpacing),
        ) {
            item(key = FIELD_KEY, contentType = FIELD_KEY) {
                SearchField(
                    query = query,
                    fieldFocus = fieldFocus,
                    voice = voice,
                    source = source,
                    downBlocked = stale,
                    onSource = onSource,
                    onSearchNow = onSearchNow,
                    modifier = Modifier
                        .insideEdges()
                        .padding(bottom = CasaSpace.medium)
                        .onFocusChanged {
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
                        showsFocusedQuality = true,
                        modifier = memory.child(shelf.key, restoreKey)
                            .onFocusChanged { if (it.hasFocus) lastArea = SearchArea.Results }
                            .graphicsLayer { this.alpha = alpha }
                            .then(if (stale) Modifier.focusProperties { onEnter = { cancelFocusChange() } } else Modifier),
                    )
                }
                stale -> items(SKELETON_SHELVES, contentType = { "skeleton" }) {
                    SkeletonShelf(title = null, cardWidth = searchCardWidth)
                }
                answer != null -> item(key = MESSAGE_KEY, contentType = MESSAGE_KEY) {
                    ScreenMessage(stringResource(R.string.search_nothing_found, answer.query))
                }
                recent.isNotEmpty() && query.text.isBlank() -> item(key = RECENT_KEY, contentType = RECENT_KEY) {
                    /* What was pressed goes away, so the field takes focus first. */
                    RecentSearches(
                        recent = recent,
                        onRecent = {
                            if (!touch) fieldFocus.tryRequestFocus()
                            onSearchFor(it)
                        },
                        onClear = {
                            if (!touch) fieldFocus.tryRequestFocus()
                            onClearRecent()
                        },
                    )
                }
                else -> item(key = MESSAGE_KEY, contentType = MESSAGE_KEY) {
                    ScreenMessage(stringResource(R.string.search_hint))
                }
            }
        }
    }
}

/* Up from the results lands on the field whichever card it comes from, not on the button above that card. */
@Composable
private fun SearchField(
    query: TextFieldState,
    fieldFocus: FocusRequester,
    voice: VoiceInput,
    source: SourceChoice,
    downBlocked: Boolean,
    onSource: (String?) -> Unit,
    onSearchNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearable = query.text.isNotEmpty()
    val filterable = source.options.isNotEmpty()
    /* The words need the room: the microphone gives its place to the way to clear them. */
    val narrow = LocalWindowLayout.current.compact
    val down = if (downBlocked) FocusRequester.Cancel else FocusRequester.Default
    val button = Modifier.focusProperties { this.down = down }
    Row(
        modifier = modifier
            .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) fieldFocus.tryRequestFocus() } }
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CasaTextField(
            state = query,
            focusRequester = fieldFocus,
            placeholder = stringResource(if (voice.listening) R.string.voice_listening else R.string.search_placeholder),
            leadingIcon = Icons.Rounded.Search.takeUnless { narrow },
            imeAction = ImeAction.Search,
            onImeAction = onSearchNow,
            doneWithAction = true,
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = fieldMaxWidth)
                .fillMaxWidth()
                .focusProperties {
                    this.down = down
                    right = if (voice.available || filterable || clearable) FocusRequester.Default else FocusRequester.Cancel
                },
        )
        if (!narrow || !clearable || voice.listening) VoiceButton(voice, contentDescription = stringResource(R.string.search_by_voice), fieldFocus = fieldFocus, modifier = button)
        if (filterable) SourceButton(source = source, onChoose = onSource, size = FieldButtonSize, iconSize = FieldButtonIconSize, modifier = button)
        if (clearable) {
            CasaIconButton(
                icon = Icons.Rounded.Clear,
                contentDescription = stringResource(R.string.search_clear_field),
                onClick = {
                    fieldFocus.tryRequestFocus()
                    query.clearText()
                },
                size = FieldButtonSize,
                iconSize = FieldButtonIconSize,
                modifier = button,
            )
        }
    }
}

/* Down from the field enters at the latest search, not at the one under its middle. */
@Composable
private fun RecentSearches(recent: List<String>, onRecent: (String) -> Unit, onClear: () -> Unit) {
    val latestFocus = remember { FocusRequester() }
    Column(modifier = Modifier.insideEdges(), verticalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        Text(text = stringResource(R.string.search_recent), style = CasaType.rowTitle, color = CasaTheme.colors.text)
        FlowRow(
            modifier = Modifier.focusRestorer(latestFocus).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.control),
        ) {
            recent.forEachIndexed { index, query ->
                CasaPill(
                    text = query,
                    onClick = { onRecent(query) },
                    icon = Icons.Rounded.History,
                    modifier = Modifier.widthIn(max = recentMaxWidth).then(if (index == 0) Modifier.focusRequester(latestFocus) else Modifier),
                )
            }
            CasaPill(text = stringResource(R.string.search_recent_clear), onClick = onClear, icon = Icons.Rounded.Clear)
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
private fun SearchPreview(text: String, results: Loadable<SearchAnswer>?, recent: List<String> = emptyList(), voice: Boolean = true, source: SourceChoice = SourceChoice()) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            SearchScreen(
                query = TextFieldState(text),
                results = results,
                shown = null,
                recent = recent,
                source = source,
                baseUrl = "",
                voice = VoiceInput(available = voice),
                request = null,
                onRequestTaken = {},
                onItem = {},
                onSearchFor = {},
                onSource = {},
                onClearRecent = {},
                onSearchNow = {},
                onRetry = {},
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchEmptyPreview() = SearchPreview("", null)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchWithoutRecogniserPreview() = SearchPreview("", null, voice = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchRecentPreview() = SearchPreview(
    "",
    null,
    listOf("quill", "the extraordinarily patient lighthouse keepers of wenmouth", "kettle", "copper harbour", "night ferry", "velmora", "slow comet", "studies"),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchLoadingPreview() = SearchPreview("quill", Loadable.Loading)

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchResultsPreview() = SearchPreview("quill", Loadable.Ready(SearchAnswer("quill", previewResults)), source = SourceChoice(previewSourceOptions, previewSourceOptions.last()))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchNothingFoundPreview() =
    SearchPreview("zzyzx", Loadable.Ready(SearchAnswer("zzyzx", SearchResults(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))))

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchFailedPreview() = SearchPreview("quill", Loadable.Failed)
