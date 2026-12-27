package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.releaseKindOf
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.detailsLine

private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60

fun formatTime(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val hours = total / SECONDS_PER_HOUR
    val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val secs = (total % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}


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

fun playlistMetaLine(tracks: List<MediaItem>?, trackCount: (Int) -> String): String =
    trackSummary(tracks, trackCount).joinToString(DETAIL_SEPARATOR)

fun artistMetaLine(albums: List<MediaItem>?, albumCount: (Int) -> String): String =
    albums?.size?.takeIf { it > 0 }?.let(albumCount).orEmpty()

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
