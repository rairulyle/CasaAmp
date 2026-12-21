package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource

const val POPULAR_TRACK_LIMIT = 10

enum class ReleaseKind { ALBUM, EP, SINGLE }

enum class ArtistTracksKind { POPULAR, ARTIST }

data class ArtistTracks(val kind: ArtistTracksKind, val tracks: List<MediaItem>)

/* An artist the server has no top tracks for (only in local files, say) still shows tracks: its own, newest album
   first, as Music Assistant's mobile app does. */
fun artistTracksOf(top: List<MediaItem>, own: List<MediaItem>): ArtistTracks =
    if (top.isNotEmpty()) {
        ArtistTracks(ArtistTracksKind.POPULAR, top.take(POPULAR_TRACK_LIMIT))
    } else {
        ArtistTracks(ArtistTracksKind.ARTIST, own.sortedByDescending { it.album?.year ?: Int.MIN_VALUE }.take(POPULAR_TRACK_LIMIT))
    }

data class ReleaseSection(val kind: ReleaseKind, val items: List<MediaItem>)

/* Compilations, live albums, soundtracks and any type a newer server adds stay with the albums, so nothing disappears. */
fun releaseKindOf(albumType: String?): ReleaseKind = when (albumType) {
    "ep" -> ReleaseKind.EP
    "single" -> ReleaseKind.SINGLE
    else -> ReleaseKind.ALBUM
}

fun releaseSections(albums: List<MediaItem>, sort: AlbumSort): List<ReleaseSection> {
    val byKind = albums.groupBy { releaseKindOf(it.albumType) }
    return ReleaseKind.entries.mapNotNull { kind -> byKind[kind]?.let { ReleaseSection(kind, it.sortedFor(sort)) } }
}

/* A release a provider lists that is not in the library is told apart by its source. */
fun releaseSourceOf(release: MediaItem, providers: ProviderNames): ProviderSource? =
    release.provider.takeIf { it != LIBRARY }?.let(providers::sourceOf)

/* The library's albums, then each provider's that are not already shown. A provider album is the library's when
   a library album maps to it (how the server resolves a provider item to its library item); across providers two
   albums are one when their types, names and versions match and their years do not differ (the core of the
   server's `compare_album`, without the external ids and track lists the listings do not carry). */
fun mergeArtistAlbums(library: List<MediaItem>, providerListings: List<List<MediaItem>>): List<MediaItem> =
    providerListings.flatten().fold(library) { shown, candidate ->
        if (shown.any { it.isSameAlbumAs(candidate) }) shown else shown + candidate
    }

private fun MediaItem.isSameAlbumAs(other: MediaItem): Boolean =
    uri == other.uri ||
        providerMappings.any { it.providerInstance == other.provider && it.itemId == other.itemId } ||
        (
            (albumType == null || other.albumType == null || albumType == other.albumType) &&
                albumNameKey(name) == albumNameKey(other.name) &&
                version.equals(other.version, ignoreCase = true) &&
                (year == null || other.year == null || year == other.year)
            )

private val retailSuffix = Regex("""(\s+[-\u2013\u2014]\s*(ep|single)\s*|\s*[(\[](ep|single)[)\]]\s*)$""", RegexOption.IGNORE_CASE)

/* As the server's `compare_album_name`: a retail suffix ("Foo - EP") is not part of the name, and case,
   accents, punctuation and spacing do not count, except a maths symbol at either edge ("Title +"). A name
   made only of symbols is decided on its raw spelling without whitespace. */
internal fun albumNameKey(name: String): String {
    val title = name.replace(retailSuffix, "").trim().lowercase()
    val core = foldAccents(title).filter { it.isLetterOrDigit() }
    if (core.isEmpty()) return title.filterNot { it.isWhitespace() }
    return title.takeWhile { it.isEdgeSymbol() } + core + title.takeLastWhile { it.isEdgeSymbol() }
}

private fun Char.isEdgeSymbol() = category == CharCategory.MATH_SYMBOL && !isLetterOrDigit()
