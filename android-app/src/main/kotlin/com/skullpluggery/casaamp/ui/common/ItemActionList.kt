package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nfc
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.library.EmptyItems
import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.library.KnownListened
import com.skullpluggery.casaamp.core.library.KnownMembers
import com.skullpluggery.casaamp.core.library.Offer
import com.skullpluggery.casaamp.core.library.PlayedMark
import com.skullpluggery.casaamp.core.library.Removal
import com.skullpluggery.casaamp.core.library.albumPage
import com.skullpluggery.casaamp.core.library.artistPage
import com.skullpluggery.casaamp.core.library.canBeLiked
import com.skullpluggery.casaamp.core.library.isSameItemAs
import com.skullpluggery.casaamp.core.library.playedMarksFor
import com.skullpluggery.casaamp.core.library.podcastPage
import com.skullpluggery.casaamp.core.library.removal
import com.skullpluggery.casaamp.core.library.trackPage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.isSpoken
import com.skullpluggery.casaamp.core.playback.hasEndlessMix
import com.skullpluggery.casaamp.core.tags.PlayTag
import com.skullpluggery.casaamp.core.tags.encodePlayTag
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

/* What can be done with an item besides opening or playing it. `page` is the item whose page it is listed on: it is not
   offered to open that again. */
class MediaActions(
    val playNext: (MediaItem) -> Unit,
    val addToQueue: (MediaItem) -> Unit,
    val shuffle: (MediaItem) -> Unit,
    val startMix: (MediaItem) -> Unit,
    val openPage: (MediaItem) -> Unit,
    val toggleLike: (MediaItem) -> Unit,
    val toggleDislike: (MediaItem) -> Unit,
    val refreshLike: suspend (MediaItem) -> Unit,
    val playlists: PlaylistChoice,
    val page: MediaItem? = null,
    /* Null where no tag can be written. */
    val writeTag: ((MediaItem) -> Unit)? = null,
    val checkEmpty: suspend (MediaItem) -> Unit = {},
    val mark: (MediaItem, PlayedMark) -> Unit = { _, _ -> },
    val addToLibrary: (MediaItem) -> Unit = {},
    val removeFromLibrary: (MediaItem) -> Unit = {},
)

/* For the menu of any card on the screen; null where cards have none. */
val LocalCardActions = compositionLocalOf<MediaActions?> { null }

val LocalListened = compositionLocalOf { KnownListened() }

val LocalLibraryMembers = compositionLocalOf { KnownMembers() }

val LocalEmptyItems = compositionLocalOf { EmptyItems() }

internal fun playNextAction(onClick: () -> Unit) = RowAction(Icons.AutoMirrored.Rounded.PlaylistPlay, R.string.action_play_next, onClick)

internal fun addToQueueAction(onClick: () -> Unit) = RowAction(Icons.AutoMirrored.Rounded.PlaylistAdd, R.string.action_add_to_queue, onClick)

internal fun shuffleAction(onClick: () -> Unit) = RowAction(Icons.Rounded.Shuffle, R.string.action_shuffle, onClick)

internal fun mixAction(onClick: () -> Unit) = RowAction(Icons.Rounded.AllInclusive, R.string.action_endless_mix, onClick)

private fun likeAction(liked: Boolean, onClick: () -> Unit) = RowAction(likeIcon(liked), likeLabel(liked), onClick, staysOpen = true)

private fun dislikeAction(disliked: Boolean, onClick: () -> Unit) =
    RowAction(dislikeIcon(disliked), if (disliked) R.string.action_remove_dislike else R.string.action_dislike, onClick, staysOpen = true)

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

private fun markAction(mark: PlayedMark, onClick: () -> Unit) = when (mark) {
    PlayedMark.PLAYED -> RowAction(Icons.Rounded.CheckCircleOutline, R.string.action_mark_played, onClick)
    PlayedMark.UNPLAYED -> RowAction(Icons.Rounded.RadioButtonUnchecked, R.string.action_mark_unplayed, onClick)
}

@get:StringRes
private val Removal.question: Int
    get() = when (this) {
        Removal.ITEM -> R.string.library_remove_confirm
        Removal.WITH_TRACKS -> R.string.library_remove_confirm_tracks
        Removal.WITH_ALBUMS_AND_TRACKS -> R.string.library_remove_confirm_albums
        Removal.DELETED -> R.string.library_remove_confirm_playlist
    }

private fun libraryAction(item: MediaItem, inLibrary: Boolean, actions: MediaActions) = if (inLibrary) {
    RowAction(Icons.Rounded.BookmarkRemove, R.string.action_remove_from_library, { actions.removeFromLibrary(item) }, confirm = item.removal.question)
} else {
    RowAction(Icons.Rounded.BookmarkAdd, R.string.action_add_to_library, { actions.addToLibrary(item) })
}

/* What is known of an item besides its likes, for what its menu offers to change. `inLibrary` is null for what the library
   cannot hold. */
internal data class ItemStanding(val marks: List<PlayedMark> = emptyList(), val inLibrary: Boolean? = null)

@Composable
internal fun standingOf(item: MediaItem) = ItemStanding(
    marks = playedMarksFor(item, LocalListened.current.of(item), isOn = isPlayingItem(item)),
    inLibrary = LocalLibraryMembers.current.isInLibrary(item),
)

/* What an item's menu offers to change about it, in a row or card and on its own page alike. */
internal fun standingActions(item: MediaItem, standing: ItemStanding, actions: MediaActions): List<RowAction> =
    standing.marks.map { mark -> markAction(mark) { actions.mark(item, mark) } } +
        listOfNotNull(standing.inLibrary?.let { libraryAction(item, it, actions) })

private fun writeTagAction(item: MediaItem, write: (MediaItem) -> Unit): RowAction? =
    encodePlayTag(PlayTag(item = item.uri))?.let { RowAction(Icons.Rounded.Nfc, R.string.action_write_tag, onClick = { write(item) }) }

internal fun pageActions(track: MediaItem, page: MediaItem?, open: (MediaItem) -> Unit): List<RowAction> = listOfNotNull(
    track.albumPage?.takeUnless { page?.mediaType == MediaType.ALBUM }
        ?.let { RowAction(Icons.Rounded.Album, R.string.action_go_to_album, onClick = { open(it) }) },
    track.artistPage?.takeUnless { page?.isSameItemAs(it) == true }
        ?.let { RowAction(Icons.Rounded.Person, R.string.action_go_to_artist, onClick = { open(it) }) },
    track.podcastPage?.takeUnless { page?.mediaType == MediaType.PODCAST }
        ?.let { RowAction(Icons.Rounded.Podcasts, R.string.action_go_to_podcast, onClick = { open(it) }) },
)

private fun trackPageAction(track: MediaItem, page: MediaItem?, open: (MediaItem) -> Unit): RowAction? =
    track.trackPage?.takeUnless { page?.isSameItemAs(it) == true }
        ?.let { RowAction(Icons.Rounded.MusicNote, R.string.action_go_to_track, onClick = { open(it) }) }

/* What an item's page shows beside Play, and leads the actions of its card or row. None for an item with nothing to play. */
internal fun playActions(item: MediaItem, playable: Boolean, playNext: () -> Unit, addToQueue: () -> Unit, shuffle: () -> Unit): List<RowAction> {
    val isTrack = item.mediaType == MediaType.TRACK
    val queues = playable && (isTrack || item.mediaType.isSpoken || item.mediaType in setOf(MediaType.ALBUM, MediaType.ARTIST, MediaType.PLAYLIST))
    return listOfNotNull(
        playNextAction(playNext).takeIf { queues },
        addToQueueAction(addToQueue).takeIf { queues },
        shuffleAction(shuffle).takeIf { queues && !isTrack && !item.mediaType.isSpoken },
    )
}

/* `key` tells one item from the next in the same place. */
@Composable
internal fun rememberOffer(key: Any?, contents: Contents): Offer {
    val last = remember(key) { arrayOfNulls<Offer>(1) }
    return (last[0]?.then(contents) ?: Offer(contents)).also { last[0] = it }
}

/* The offer for an item in a menu or row, which reads its contents if they are not known. */
@Composable
internal fun checkedOffer(item: MediaItem, actions: MediaActions): Offer {
    LaunchedEffect(item.uri) { actions.checkEmpty(item) }
    return rememberOffer(item.uri, LocalEmptyItems.current.contentsOf(item))
}

/* In the menu of a row or card. Only a card offers a dislike (`offersDislike`). */
internal fun actionsFor(
    item: MediaItem,
    likes: KnownLikes,
    offer: Offer,
    actions: MediaActions,
    offersDislike: Boolean = false,
    standing: ItemStanding = ItemStanding(),
): List<RowAction> {
    val isTrack = item.mediaType == MediaType.TRACK
    val playable = offer.plays
    val plays = playActions(item, playable, { actions.playNext(item) }, { actions.addToQueue(item) }, { actions.shuffle(item) })
    return plays.takeUnless { offer.late }.orEmpty() + (if (isTrack || item.mediaType == MediaType.PODCAST_EPISODE) pageActions(item, actions.page, actions.openPage) else emptyList()) + listOfNotNull(
        trackPageAction(item, actions.page, actions.openPage),
        mixAction { actions.startMix(item) }.takeIf { playable && hasEndlessMix(item.mediaType) },
        likeAction(likes.isLiked(item)) { actions.toggleLike(item) }.takeIf { item.canBeLiked },
        dislikeAction(likes.isDisliked(item)) { actions.toggleDislike(item) }.takeIf { offersDislike && item.canBeLiked && likes.canDislike },
        addToPlaylistAction(item, actions.playlists).takeIf { isTrack && item.canBeLiked },
    ) + standingActions(item, standing, actions) + plays.takeIf { offer.late }.orEmpty() + listOfNotNull(actions.writeTag?.takeIf { playable }?.let { writeTagAction(item, it) })
}

private val menuIconSize = 18.dp

/* Goes in an anchored menu. An action with a menu of its own shows it in place of this one. */
@Composable
internal fun ColumnScope.ItemMenu(item: MediaItem, actions: MediaActions, offersDislike: Boolean = false, close: () -> Unit) {
    RefreshLike(item, actions.refreshLike)
    ActionMenu(actionsFor(item, LocalLikes.current, checkedOffer(item, actions), actions, offersDislike = offersDislike, standing = standingOf(item)), close)
}

@Composable
internal fun ColumnScope.ActionMenu(actions: List<RowAction>, close: () -> Unit) {
    var nested by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    nested?.let { return it() }
    val firstFocus = remember { FocusRequester() }
    InitialFocusEffect { firstFocus.tryRequestFocus() }
    actions.forEachIndexed { index, action ->
        val menu = action.menu
        val confirming = rememberConfirming(action.label)
        val asks = action.confirm?.takeIf { confirming.asking }
        MenuRow(
            text = stringResource(asks ?: action.label),
            textColor = if (asks == null) Color.Unspecified else CasaTheme.colors.error,
            onClick = {
                when {
                    menu != null -> nested = { menu(close) }
                    action.confirm != null && !confirming.press() -> Unit
                    else -> {
                        if (!action.staysOpen) close()
                        action.onClick()
                    }
                }
            },
            modifier = (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier).onFocusChanged { if (!it.isFocused) confirming.drop() },
            icon = { Icon(imageVector = action.icon, contentDescription = null, modifier = Modifier.size(menuIconSize)) },
        )
    }
}
