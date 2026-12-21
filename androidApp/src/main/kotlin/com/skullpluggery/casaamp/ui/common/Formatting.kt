package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames

private const val SECONDS_PER_HOUR = 3600
private const val SECONDS_PER_MINUTE = 60
private const val HZ_PER_KHZ = 1000

fun formatTime(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val hours = total / SECONDS_PER_HOUR
    val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val secs = (total % SECONDS_PER_MINUTE).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$secs" else "$minutes:$secs"
}

fun qualityLabel(quality: StreamQualityInfo?): String? {
    val codec = quality?.codec?.takeUnless { it.isBlank() } ?: return null
    if (quality.sampleRate <= 0 || quality.bitDepth <= 0) return null
    val kiloHertz = if (quality.sampleRate % HZ_PER_KHZ == 0) {
        (quality.sampleRate / HZ_PER_KHZ).toString()
    } else {
        (quality.sampleRate.toDouble() / HZ_PER_KHZ).toString()
    }
    return "${codec.uppercase()} ${quality.bitDepth}/$kiloHertz"
}

private const val META_SEPARATOR = " · "

private fun trackSummary(tracks: List<MediaItem>?, trackCount: (Int) -> String): List<String> {
    if (tracks.isNullOrEmpty()) return emptyList()
    val total = tracks.sumOf { it.duration }
    return listOfNotNull(trackCount(tracks.size), total.takeIf { it > 0 }?.let { formatTime(it.toDouble()) })
}

fun albumMetaLine(album: MediaItem, tracks: List<MediaItem>?, trackCount: (Int) -> String): String =
    (listOfNotNull(album.artistNames.ifEmpty { null }, album.year?.toString()) + trackSummary(tracks, trackCount))
        .joinToString(META_SEPARATOR)

fun playlistMetaLine(tracks: List<MediaItem>?, trackCount: (Int) -> String): String =
    trackSummary(tracks, trackCount).joinToString(META_SEPARATOR)

fun artistMetaLine(albums: List<MediaItem>?, albumCount: (Int) -> String): String =
    albums?.size?.takeIf { it > 0 }?.let(albumCount).orEmpty()

/* The index of each track that starts a new disc, with that disc's number; the first disc has no break. */
fun discStarts(tracks: List<MediaItem>): Map<Int, Int> =
    tracks.zipWithNext().withIndex()
        .filter { (_, pair) -> pair.first.discNumber != pair.second.discNumber }
        .associate { (index, pair) -> index + 1 to pair.second.discNumber }

/* The types the artist page folds into its Albums section, named on their cards so they stay told apart. */
@StringRes
fun foldedTypeOf(albumType: String?): Int? = when (albumType) {
    "live" -> R.string.album_type_live
    "compilation" -> R.string.album_type_compilation
    "soundtrack" -> R.string.album_type_soundtrack
    else -> null
}

@StringRes
fun albumKindOf(albumType: String?): Int = when (albumType) {
    "single" -> R.string.item_kind_single
    "ep" -> R.string.item_kind_ep
    else -> foldedTypeOf(albumType) ?: R.string.item_kind_album
}

fun releaseCardLine(release: MediaItem, source: String? = null, name: (Int) -> String): String =
    listOfNotNull(foldedTypeOf(release.albumType)?.let(name), release.year?.toString(), source).joinToString(META_SEPARATOR)

private const val LIBRARY_PROVIDER = "library"

/* A release a provider lists that is not in the library is told apart by its source's name. */
fun releaseSourceOf(release: MediaItem, providers: ProviderNames): String? =
    release.provider.takeIf { it != LIBRARY_PROVIDER }?.let(providers::nameOf)
