package com.skullpluggery.casaamp.ui.common

import android.content.res.Resources
import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.AlbumKind
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.knownAlbumKindOf
import com.skullpluggery.casaamp.core.library.releaseKindOf
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.model.formatTime
import com.skullpluggery.casaamp.core.model.spokenTime

fun Resources.spokenTime(seconds: Double): String = spokenTime(
    seconds,
    hours = { getQuantityString(R.plurals.spoken_hours, it, it) },
    minutes = { getQuantityString(R.plurals.spoken_minutes, it, it) },
    secs = { getQuantityString(R.plurals.spoken_seconds, it, it) },
)

private fun trackSummary(tracks: List<MediaItem>?, trackCount: (Int) -> String): List<String> {
    if (tracks.isNullOrEmpty()) return emptyList()
    val total = tracks.sumOf { it.duration }
    return listOfNotNull(trackCount(tracks.size), total.takeIf { it > 0 }?.let { formatTime(it.toDouble()) })
}

fun albumMetaLine(album: MediaItem, tracks: List<MediaItem>?, trackCount: (Int) -> String): String =
    (listOfNotNull(album.year?.toString()) + trackSummary(tracks, trackCount))
        .joinToString(DETAIL_SEPARATOR)

fun trackMetaLine(track: MediaItem): String =
    detailsLine(track.version, track.duration.takeIf { it > 0 }?.let { formatTime(it.toDouble()) })

/* A new audiobook says nothing of it; in a list of episodes `new` tells one from the others. */
fun listenedLine(listened: Listened?, played: String, stoppedAt: (String) -> String, playingAt: (String) -> String, new: String = ""): String = when (listened) {
    null, Listened.New -> new
    is Listened.Partly -> stoppedAt(formatTime(listened.seconds.toDouble()))
    is Listened.Playing -> playingAt(formatTime(listened.seconds.toDouble()))
    Listened.Played -> played
}

fun playlistMetaLine(tracks: List<MediaItem>?, trackCount: (Int) -> String): String =
    trackSummary(tracks, trackCount).joinToString(DETAIL_SEPARATOR)

fun countMetaLine(items: List<MediaItem>?, count: (Int) -> String): String =
    items?.size?.takeIf { it > 0 }?.let(count).orEmpty()

/* The index of each track that starts a new disc, with that disc's number; the first disc has no break. */
fun discStarts(tracks: List<MediaItem>): Map<Int, Int> =
    tracks.zipWithNext().withIndex()
        .filter { (_, pair) -> pair.first.discNumber != pair.second.discNumber }
        .associate { (index, pair) -> index + 1 to pair.second.discNumber }

@get:StringRes
private val AlbumKind.label: Int
    get() = when (this) {
        AlbumKind.ALBUM -> R.string.item_kind_album
        AlbumKind.EP -> R.string.item_kind_ep
        AlbumKind.SINGLE -> R.string.item_kind_single
        AlbumKind.LIVE -> R.string.album_type_live
        AlbumKind.COMPILATION -> R.string.album_type_compilation
        AlbumKind.SOUNDTRACK -> R.string.album_type_soundtrack
    }

/* The types the artist page folds into its Albums section, named on their cards so they stay told apart. */
@StringRes
fun foldedTypeOf(albumType: String?): Int? =
    knownAlbumKindOf(albumType)?.takeIf { it != AlbumKind.ALBUM && releaseKindOf(albumType) == ReleaseKind.ALBUM }?.label

/* What an item is, in one word, for the hero and the item's own page. Null for an album whose kind is not known. */
@StringRes
fun itemKindOf(item: MediaItem): Int? = when (item.mediaType) {
    MediaType.ALBUM -> knownAlbumKindOf(item.albumType)?.label
    MediaType.ARTIST -> R.string.item_kind_artist
    MediaType.PLAYLIST -> R.string.item_kind_playlist
    MediaType.TRACK -> R.string.item_kind_track
    MediaType.RADIO -> R.string.card_radio
    MediaType.GENRE -> R.string.item_kind_genre
    MediaType.AUDIOBOOK -> R.string.item_kind_audiobook
    MediaType.PODCAST -> R.string.item_kind_podcast
    MediaType.PODCAST_EPISODE -> R.string.item_kind_episode
    MediaType.FOLDER, MediaType.UNKNOWN -> null
}

/* The same for a card, which also calls an album of an unknown kind one. */
@StringRes
internal fun cardKindOf(item: MediaItem): Int? = itemKindOf(item) ?: R.string.item_kind_album.takeIf { item.mediaType == MediaType.ALBUM }

fun releaseCardLine(release: MediaItem, name: (Int) -> String): String =
    listOfNotNull(foldedTypeOf(release.albumType)?.let(name), release.year?.toString()).joinToString(DETAIL_SEPARATOR)

fun versionCardLine(album: MediaItem, name: (Int) -> String): String =
    listOfNotNull(album.version.ifBlank { itemKindOf(album)?.let(name) }, album.year?.toString()).joinToString(DETAIL_SEPARATOR)
