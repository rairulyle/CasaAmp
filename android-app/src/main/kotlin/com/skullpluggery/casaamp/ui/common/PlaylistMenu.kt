package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val menuMaxHeight = 288.dp
private val menuWidth = 280.dp

/* `editable` is null when the playlists could not be read. */
class PlaylistChoice(val editable: suspend () -> List<MediaItem>?, val add: (track: MediaItem, playlist: MediaItem) -> Unit)

/* Goes in an anchored menu, also in place of what it held: the playlists a track can go to, the last played first. */
@Composable
fun PlaylistMenu(choice: PlaylistChoice, onPick: (MediaItem) -> Unit) {
    val playlists by produceState<Loadable<List<MediaItem>>>(Loadable.Loading, choice) {
        value = choice.editable()?.let { Loadable.Ready(it) } ?: Loadable.Failed
    }
    MenuText(stringResource(R.string.action_add_to_playlist))
    when (val shown = playlists) {
        Loadable.Loading -> MenuText(stringResource(R.string.library_loading))
        Loadable.Failed -> MenuText(stringResource(R.string.playback_failed))
        is Loadable.Ready -> if (shown.value.isEmpty()) MenuText(stringResource(R.string.playlists_none_editable)) else Playlists(shown.value, onPick)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Playlists(playlists: List<MediaItem>, onPick: (MediaItem) -> Unit) {
    val firstFocus = remember { FocusRequester() }
    /* The first row takes focus on its own, where a quick second press on what opened the list would pick it. */
    val pickBlock = remember { PlayBlock().apply { start() } }
    InitialFocusEffect {
        firstFocus.tryRequestFocus()
        pickBlock.start()
    }
    /* Room for the focus ring, which a list clips at its ends. */
    val ringRoom = CasaSpace.focusRingWidth
    val scrolling = with(LocalDensity.current) { remember(this) { ScrollOnlyAsNeeded(margin = ringRoom.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
        LazyColumn(
            modifier = Modifier.size(menuWidth, (LocalWindowLayout.current.menuRowHeight * playlists.size + ringRoom * 2).coerceAtMost(menuMaxHeight)).ignoresPressFromBefore(),
            contentPadding = PaddingValues(vertical = ringRoom),
        ) {
            itemsIndexed(playlists, key = { _, playlist -> playlist.uri }) { index, playlist ->
                MenuRow(
                    text = playlist.name,
                    onClick = { pickBlock.unlessBlocked { onPick(playlist) } },
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
    }
}

@Composable
private fun MenuText(text: String) =
    Text(text = text, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = CasaSpace.control, vertical = CasaSpace.small))
