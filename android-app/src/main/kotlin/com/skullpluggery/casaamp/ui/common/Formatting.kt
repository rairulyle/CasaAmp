package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.Listened
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.releaseKindOf
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.model.formatTime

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

/* The types the artist page folds into its Albums section, named on their cards so they stay told apart. */
@StringRes
fun foldedTypeOf(albumType: String?): Int? = if (releaseKindOf(albumType) != ReleaseKind.ALBUM) null else when (albumType) {
    "live" -> R.string.album_type_live
    "compilation" -> R.string.album_type_compilation
    "soundtrack" -> R.string.album_type_soundtrack
    else -> null
}

@StringRes
fun albumKindOf(albumType: String?): Int = when (releaseKindOf(albumType)) {
    ReleaseKind.SINGLE -> R.string.item_kind_single
    ReleaseKind.EP -> R.string.item_kind_ep
    ReleaseKind.ALBUM -> foldedTypeOf(albumType) ?: R.string.item_kind_album
}

fun releaseCardLine(release: MediaItem, name: (Int) -> String): String =
    listOfNotNull(foldedTypeOf(release.albumType)?.let(name), release.year?.toString()).joinToString(DETAIL_SEPARATOR)

fun versionCardLine(album: MediaItem, name: (Int) -> String): String =
    listOfNotNull(album.version.ifBlank { name(albumKindOf(album.albumType)) }, album.year?.toString()).joinToString(DETAIL_SEPARATOR)
