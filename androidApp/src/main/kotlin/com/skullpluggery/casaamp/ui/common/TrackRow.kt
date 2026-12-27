package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.library.albumPage
import com.skullpluggery.casaamp.core.library.artistPage
import com.skullpluggery.casaamp.core.library.canBeLiked
import com.skullpluggery.casaamp.core.library.isSameItemAs
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

private val leadSize = 48.dp
private const val SKELETON_ROWS = 6

/* What plays now, for lists to mark it. */
val LocalPlayingItem = compositionLocalOf<MediaItem?> { null }

@Composable
@ReadOnlyComposable
internal fun isPlayingItem(item: MediaItem): Boolean = LocalPlayingItem.current?.let { item.isSameItemAs(it) || it.isSameItemAs(item) } == true

/* `page` is the item whose page the rows are on: they do not offer to open it again. */
class TrackActions(
    val playNext: (MediaItem) -> Unit,
    val addToQueue: (MediaItem) -> Unit,
    val startMix: (MediaItem) -> Unit,
    val openPage: (MediaItem) -> Unit,
    val toggleLike: (MediaItem) -> Unit,
    val playlists: PlaylistChoice,
    val page: MediaItem? = null,
)

internal fun pageActions(track: MediaItem, page: MediaItem?, open: (MediaItem) -> Unit): List<RowAction> = listOfNotNull(
    track.albumPage?.takeUnless { page?.mediaType == MediaType.ALBUM }
        ?.let { RowAction(Icons.Rounded.Album, R.string.action_go_to_album, onClick = { open(it) }) },
    track.artistPage?.takeUnless { page?.isSameItemAs(it) == true }
        ?.let { RowAction(Icons.Rounded.Person, R.string.action_go_to_artist, onClick = { open(it) }) },
)

private fun addToPlaylistAction(track: MediaItem, playlists: PlaylistChoice) = RowAction(
    icon = Icons.Rounded.LibraryAdd,
    label = R.string.action_add_to_playlist,
    menu = { close ->
        PlaylistMenu(playlists) {
            close()
            playlists.add(track, it)
        }
    },
)

@Composable
fun TrackRow(
    track: MediaItem,
    artUrl: String?,
    number: Int?,
    onClick: () -> Unit,
    actions: TrackActions,
    modifier: Modifier = Modifier,
    secondLine: String = track.artistNames,
) {
    val rowFocus = remember { FocusRequester() }
    val firstActionFocus = remember { FocusRequester() }
    var actionsOpen by remember { mutableStateOf(false) }
    val playBlock = remember { PlayBlock() }
    val act: ((MediaItem) -> Unit) -> () -> Unit = { action ->
        {
            action(track)
            playBlock.start()
            rowFocus.requestFocus()
        }
    }
    /* The row takes focus first: it closes the actions, and is what Back comes back to. */
    val open: (MediaItem) -> Unit = { item ->
        playBlock.start()
        rowFocus.requestFocus()
        actions.openPage(item)
    }
    ExpandableRow(
        expanded = actionsOpen,
        onExpandedChange = { actionsOpen = it },
        canExpand = true,
        onClick = { playBlock.unlessBlocked(onClick) },
        rowFocus = rowFocus,
        firstActionFocus = firstActionFocus,
        modifier = modifier.reportsFocus(track, showsQuality = true),
        actions = {
            val liked = LocalLikes.current.isLiked(track)
            RowActions(
                actions = listOf(
                    RowAction(Icons.AutoMirrored.Rounded.PlaylistPlay, R.string.action_play_next, act(actions.playNext)),
                    RowAction(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.action_add_to_queue, act(actions.addToQueue)),
                ) + pageActions(track, actions.page, open) +
                    listOfNotNull(
                        RowAction(Icons.Rounded.AllInclusive, R.string.action_endless_mix, act(actions.startMix)),
                        RowAction(likeIcon(liked), likeLabel(liked), { actions.toggleLike(track) }).takeIf { track.canBeLiked },
                        addToPlaylistAction(track, actions.playlists).takeIf { track.canBeLiked },
                    ),
                firstFocus = firstActionFocus,
                rowFocus = rowFocus,
            )
        },
    ) { focused ->
        TrackRowContent(track = track, artUrl = artUrl, number = number, secondLine = secondLine, focused = focused)
    }
}

@Composable
private fun TrackRowContent(track: MediaItem, artUrl: String?, number: Int?, secondLine: String, focused: Boolean) {
    val providers = LocalProviderNames.current
    val quality = remember(track, providers) { listedQualityOf(track, providers) }
    val playing = isPlayingItem(track)
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(modifier = Modifier.size(leadSize), contentAlignment = Alignment.Center) {
                Text(text = number.toString(), style = CasaType.timecode, color = CasaTheme.colors.textTertiary)
            }
        } else {
            Artwork(url = artUrl, modifier = Modifier.size(leadSize), shape = CasaTheme.shapes.thumb)
        }
        RowText(
            line = quality,
            focused = focused,
            title = track.name,
            details = secondLine,
            modifier = Modifier.weight(1f),
            titleColor = if (playing) CasaTheme.colors.accent else CasaTheme.colors.text,
        )
        if (playing) PlayingMark()
        if (track.duration > 0) {
            Text(text = formatTime(track.duration.toDouble()), style = CasaType.timecode, color = CasaTheme.colors.textTertiary)
        }
        RowChevron(visible = focused)
    }
}

@Composable
fun SkeletonTrackRows(modifier: Modifier = Modifier, numbered: Boolean = false) {
    val pulse by rememberSkeletonPulse()
    Column(
        modifier = modifier.graphicsLayer {
            alpha = pulse
            compositingStrategy = CompositingStrategy.ModulateAlpha
        },
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        repeat(SKELETON_ROWS) {
            Row(
                modifier = Modifier.height(ExpandableRowHeight).padding(horizontal = CasaSpace.small),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(leadSize), contentAlignment = Alignment.Center) {
                    Box(modifier = Modifier.size(if (numbered) CasaSpace.medium else leadSize).background(CasaTheme.colors.fill, CasaTheme.shapes.thumb))
                }
                Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                    Box(modifier = Modifier.size(MediaCardWidth * 1.5f, CasaSpace.medium).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                    Box(modifier = Modifier.size(MediaCardWidth, CasaSpace.control).background(CasaTheme.colors.fill, CasaTheme.shapes.card))
                }
            }
        }
    }
}

internal val previewTracks = listOf(
    "Northern Lights" to 212,
    "Paper Boats" to 187,
    "A Very Long Song Title That Keeps Going Well Past the Edge of the Row" to 254,
    "Slow Tide" to 301,
    "Glass Hours" to 3_725,
).mapIndexed { index, (name, seconds) ->
    previewItem(MediaType.TRACK, name, artists = "The Example Band").copy(duration = seconds, trackNumber = index + 1)
}

internal val previewPlaylists = PlaylistChoice({ emptyList() }) { _, _ -> }

internal val previewTrackActions = TrackActions({}, {}, {}, {}, {}, previewPlaylists)

@Preview(device = "id:tv_1080p")
@Composable
private fun TrackRowPreview() {
    CasaAmpTheme {
        Column(
            modifier = Modifier.background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            previewTracks.forEachIndexed { index, track ->
                TrackRow(track = track, artUrl = null, number = (index + 1).takeIf { index < 2 }, onClick = {}, actions = previewTrackActions)
            }
            SkeletonTrackRows()
        }
    }
}
