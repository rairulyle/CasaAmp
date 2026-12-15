package com.skullpluggery.casaamp.ui.tv.item

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.AlignedScrolling
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.MediaShelf
import com.skullpluggery.casaamp.ui.common.ScrollRoom
import com.skullpluggery.casaamp.ui.common.SkeletonShelf
import com.skullpluggery.casaamp.ui.common.SkeletonTrackRows
import com.skullpluggery.casaamp.ui.common.TrackActions
import com.skullpluggery.casaamp.ui.common.TrackRow
import com.skullpluggery.casaamp.ui.common.TrackRowHeight
import com.skullpluggery.casaamp.ui.common.albumMetaLine
import com.skullpluggery.casaamp.ui.common.artistMetaLine
import com.skullpluggery.casaamp.ui.common.discStarts
import com.skullpluggery.casaamp.ui.common.bottomCut
import com.skullpluggery.casaamp.ui.common.scrollEdges
import com.skullpluggery.casaamp.ui.common.playlistMetaLine
import com.skullpluggery.casaamp.ui.common.previewItem
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.common.previewTrackActions
import com.skullpluggery.casaamp.ui.common.previewTracks
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaColors
import com.skullpluggery.casaamp.ui.common.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import kotlinx.coroutines.launch

private val headerArtSize = 256.dp
private const val HEADER_KEY = "header"
private const val ALBUMS_KEY = "albums"
private const val TRACKS_TITLE_KEY = "tracks-title"
private const val TRACKS_STATE_KEY = "tracks-state"

private fun trackKey(index: Int) = "track:$index"

class ItemActions(
    val play: () -> Unit,
    val playNext: () -> Unit,
    val addToQueue: () -> Unit,
    val playTrack: (MediaItem) -> Unit,
    val openAlbum: (MediaItem) -> Unit,
    val retry: () -> Unit,
    val track: TrackActions,
)

private class FocusedRow(var key: String? = null)

@Composable
private fun metaLineOf(header: MediaItem, tracks: Loadable<List<MediaItem>>, albums: Loadable<List<MediaItem>>): String {
    val resources = LocalResources.current
    val trackCount = { n: Int -> resources.getQuantityString(R.plurals.item_track_count, n, n) }
    val readyTracks = (tracks as? Loadable.Ready)?.value
    return when (header.mediaType) {
        MediaType.ALBUM -> albumMetaLine(header, readyTracks, trackCount)
        MediaType.PLAYLIST -> playlistMetaLine(readyTracks, trackCount)
        MediaType.ARTIST -> artistMetaLine((albums as? Loadable.Ready)?.value) { n ->
            resources.getQuantityString(R.plurals.item_album_count, n, n)
        }
        else -> ""
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ItemScreen(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    albums: Loadable<List<MediaItem>>,
    baseUrl: String,
    actions: ItemActions,
) {
    /* As on Home, the focused row is noted without state and becomes the restore target only when focus
       leaves the list or something on the page is opened. */
    var lastKey by rememberSaveable { mutableStateOf<String?>(null) }
    val focused = remember { FocusedRow() }
    val lastFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val state = rememberLazyListState()
    val restoreKey = lastKey.takeUnless { it == HEADER_KEY }
    val noted = { key: String -> Modifier.onFocusChanged { if (it.hasFocus) focused.key = key } }
    val restorable = { key: String -> if (key == restoreKey) Modifier.focusRequester(lastFocus) else Modifier }
    val isArtist = header.mediaType == MediaType.ARTIST
    val scope = rememberCoroutineScope()
    val retry = {
        if (!playFocus.tryRequestFocus()) {
            scope.launch {
                state.scrollToItem(0)
                playFocus.tryRequestFocus()
            }
        }
        actions.retry()
    }

    AlignedScrolling(state) { endRoom ->
        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .scrollEdges(CasaSpace.small, state::bottomCut)
                .onFocusChanged { if (!it.hasFocus) focused.key?.let { lastKey = it } }
                .focusRestorer(if (restoreKey != null) lastFocus else playFocus)
                .focusGroup(),
            contentPadding = PaddingValues(top = ScrollRoom, bottom = endRoom(TrackRowHeight)),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            item(key = HEADER_KEY, contentType = HEADER_KEY) {
                Header(
                    header = header,
                    metaLine = metaLineOf(header, tracks, albums),
                    artUrl = remember(baseUrl, header.art) { artworkUrl(baseUrl, header.art, ArtSize.S512) },
                    actions = actions,
                    playFocus = playFocus,
                    modifier = noted(HEADER_KEY),
                )
            }
            if (isArtist) {
                item(key = ALBUMS_KEY, contentType = ALBUMS_KEY) {
                    AlbumsSection(
                        albums = albums,
                        baseUrl = baseUrl,
                        onAlbum = {
                            lastKey = ALBUMS_KEY
                            actions.openAlbum(it)
                        },
                        onRetry = retry,
                        modifier = noted(ALBUMS_KEY).then(restorable(ALBUMS_KEY)),
                    )
                }
                if (tracks != Loadable.Ready(emptyList<MediaItem>())) {
                    item(key = TRACKS_TITLE_KEY, contentType = TRACKS_TITLE_KEY) { SectionTitle(stringResource(R.string.item_tracks)) }
                }
            }
            tracksSection(
                header = header,
                tracks = tracks,
                baseUrl = baseUrl,
                onTrack = { index, track ->
                    lastKey = trackKey(index)
                    actions.playTrack(track)
                },
                actions = actions,
                onRetry = retry,
                rowModifier = { key -> noted(key).then(restorable(key)) },
            )
        }
    }
}

private fun LazyListScope.tracksSection(
    header: MediaItem,
    tracks: Loadable<List<MediaItem>>,
    baseUrl: String,
    onTrack: (Int, MediaItem) -> Unit,
    actions: ItemActions,
    onRetry: () -> Unit,
    rowModifier: (String) -> Modifier,
) {
    when (tracks) {
        Loadable.Loading -> item(key = TRACKS_STATE_KEY, contentType = "skeleton") {
            SkeletonTrackRows(modifier = Modifier.padding(horizontal = CasaSpace.control))
        }
        Loadable.Failed -> item(key = TRACKS_STATE_KEY, contentType = "failed") {
            SectionMessage(stringResource(R.string.item_failed), onRetry = onRetry, modifier = rowModifier(TRACKS_STATE_KEY))
        }
        is Loadable.Ready -> {
            if (tracks.value.isEmpty() && header.mediaType != MediaType.ARTIST) {
                item(key = TRACKS_STATE_KEY, contentType = "empty") { SectionMessage(stringResource(R.string.item_no_tracks)) }
            }
            val numbered = header.mediaType == MediaType.ALBUM
            val discs = if (numbered) discStarts(tracks.value) else emptyMap()
            tracks.value.forEachIndexed { index, track ->
                discs[index]?.let { disc ->
                    item(key = "disc:$disc", contentType = "disc") { DiscTitle(disc) }
                }
                item(key = trackKey(index), contentType = "track") {
                    TrackRow(
                        track = track,
                        artUrl = if (numbered) null else remember(baseUrl, track) { artworkUrl(baseUrl, track.art, ArtSize.S160) },
                        number = if (numbered) track.trackNumber.takeIf { it > 0 } ?: (index + 1) else null,
                        onClick = { onTrack(index, track) },
                        actions = actions.track,
                        modifier = rowModifier(trackKey(index)).padding(horizontal = CasaSpace.control),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(
    header: MediaItem,
    metaLine: String,
    artUrl: String?,
    actions: ItemActions,
    playFocus: FocusRequester,
    modifier: Modifier,
) {
    val kind = when (header.mediaType) {
        MediaType.ARTIST -> R.string.item_kind_artist
        MediaType.PLAYLIST -> R.string.item_kind_playlist
        else -> R.string.item_kind_album
    }
    Row(
        modifier = modifier.padding(horizontal = CasaSpace.control).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
        verticalAlignment = Alignment.Bottom,
    ) {
        Artwork(
            url = artUrl,
            modifier = Modifier.size(headerArtSize),
            shape = if (header.mediaType == MediaType.ARTIST) CircleShape else CasaSpace.largeArtShape,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = stringResource(kind).uppercase(), style = CasaType.badge, color = CasaColors.textTertiary)
            Spacer(modifier = Modifier.height(CasaSpace.small))
            Text(text = header.name, style = CasaType.hero, color = CasaColors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = metaLine,
                style = CasaType.body,
                color = CasaColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = CasaSpace.small),
            )
            Spacer(modifier = Modifier.height(CasaSpace.large))
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.control)) {
                CasaPill(
                    text = stringResource(R.string.action_play),
                    onClick = actions.play,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.focusRequester(playFocus),
                )
                CasaPill(text = stringResource(R.string.action_play_next), onClick = actions.playNext, icon = Icons.AutoMirrored.Rounded.PlaylistPlay)
                CasaPill(text = stringResource(R.string.action_add_to_queue), onClick = actions.addToQueue, icon = Icons.AutoMirrored.Rounded.PlaylistAdd)
            }
        }
    }
}

@Composable
private fun AlbumsSection(
    albums: Loadable<List<MediaItem>>,
    baseUrl: String,
    onAlbum: (MediaItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val title = stringResource(R.string.item_albums)
    when (albums) {
        Loadable.Loading -> SkeletonShelf(title = title, modifier = modifier)
        Loadable.Failed -> Column(modifier = modifier) {
            SectionTitle(title)
            SectionMessage(stringResource(R.string.item_albums_failed), onRetry = onRetry)
        }
        is Loadable.Ready -> if (albums.value.isNotEmpty()) {
            MediaShelf(title = title, items = albums.value, baseUrl = baseUrl, onItem = onAlbum, modifier = modifier.padding(top = CasaSpace.medium))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = CasaType.rowTitle,
        color = CasaColors.text,
        modifier = Modifier.padding(start = CasaSpace.control, end = CasaSpace.control, top = CasaSpace.medium),
    )
}

@Composable
private fun DiscTitle(disc: Int) {
    Text(
        text = stringResource(R.string.item_disc, disc),
        style = CasaType.caption,
        color = CasaColors.textSecondary,
        modifier = Modifier.padding(start = CasaSpace.control + CasaSpace.small, top = CasaSpace.medium),
    )
}

@Composable
private fun SectionMessage(text: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    Column(
        modifier = modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.medium),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        Text(text = text, style = CasaType.body, color = CasaColors.textSecondary)
        onRetry?.let { CasaPill(text = stringResource(R.string.action_retry), onClick = it) }
    }
}

private val previewActions = ItemActions({}, {}, {}, {}, {}, {}, previewTrackActions)

private val previewAlbum = previewItem(MediaType.ALBUM, "Quiet Hours", "The Example Band", year = 1983)

@Composable
private fun ItemPreview(header: MediaItem, tracks: Loadable<List<MediaItem>>, albums: Loadable<List<MediaItem>> = Loadable.Ready(emptyList())) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaColors.background).padding(CasaSpace.edgeHorizontal)) {
            ItemScreen(header = header, tracks = tracks, albums = albums, baseUrl = "", actions = previewActions)
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemAlbumPreview() = ItemPreview(previewAlbum, Loadable.Ready(previewTracks))

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemPlaylistPreview() =
    ItemPreview(previewItem(MediaType.PLAYLIST, "The Very Long Drive North Through the Night and Into the Morning"), Loadable.Ready(previewTracks))

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemArtistPreview() = ItemPreview(
    previewItem(MediaType.ARTIST, "The Example Band"),
    Loadable.Ready(previewTracks),
    Loadable.Ready(previewShelfItems.filter { it.mediaType == MediaType.ALBUM }),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemLoadingPreview() = ItemPreview(previewItem(MediaType.ARTIST, "The Example Band"), Loadable.Loading, Loadable.Loading)

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemFailedPreview() = ItemPreview(previewAlbum, Loadable.Failed)
