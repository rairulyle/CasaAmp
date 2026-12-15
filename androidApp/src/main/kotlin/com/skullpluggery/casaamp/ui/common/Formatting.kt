package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.MediaItem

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

fun qualityLabel(format: AudioFormat?): String? {
    val codec = format?.contentType?.takeUnless { it.isBlank() || it == "?" } ?: return null
    if (format.sampleRate <= 0 || format.bitDepth <= 0) return null
    val kiloHertz = if (format.sampleRate % HZ_PER_KHZ == 0) {
        (format.sampleRate / HZ_PER_KHZ).toString()
    } else {
        (format.sampleRate.toDouble() / HZ_PER_KHZ).toString()
    }
    return "${codec.uppercase()} ${format.bitDepth}/$kiloHertz"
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
