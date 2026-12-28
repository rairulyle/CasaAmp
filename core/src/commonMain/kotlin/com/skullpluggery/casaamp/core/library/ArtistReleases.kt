package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource

const val POPULAR_TRACK_LIMIT = 10

enum class ReleaseKind(val sorts: SortSection) {
    ALBUM(SortSection.ARTIST_ALBUMS),
    EP(SortSection.ARTIST_EPS),
    SINGLE(SortSection.ARTIST_SINGLES),
}

/* An artist's releases as each source lists them, the providers' by instance. Merging them takes a while for a long list. */
data class ArtistReleases(val library: List<MediaItem>, val byProvider: Map<String, List<MediaItem>> = emptyMap()) {
    val all: List<MediaItem> by lazy { mergeArtistAlbums(library, byProvider.values.toList()) }

    fun sources(providers: ProviderNames): List<SourceOption> =
        listOfNotNull(librarySource.takeIf { library.isNotEmpty() }) + providers.sourcesOf(byProvider.filterValues { it.isNotEmpty() }.keys)

    fun from(source: SourceOption?): List<MediaItem> = when (source) {
        null -> all
        librarySource -> library
        else -> mergeArtistAlbums(emptyList(), source.instances.mapNotNull(byProvider::get))
    }
}

enum class ArtistTracksKind(val sorts: SortSection) {
    POPULAR(SortSection.ARTIST_POPULAR),
    ARTIST(SortSection.ARTIST_TRACKS),
}

data class ArtistTracks(val kind: ArtistTracksKind, val tracks: List<MediaItem>)

/* An artist the server has no top tracks for (only in local files, say) still shows tracks: its own, newest album
   first, as Music Assistant's mobile app does. */
fun artistTracksOf(top: List<MediaItem>, own: List<MediaItem>): ArtistTracks =
    if (top.isNotEmpty()) {
        ArtistTracks(ArtistTracksKind.POPULAR, top.take(POPULAR_TRACK_LIMIT))
    } else {
        ArtistTracks(ArtistTracksKind.ARTIST, own.sortedByDescending { it.album?.year ?: Int.MIN_VALUE }.take(POPULAR_TRACK_LIMIT))
    }

data class ReleaseSection(val kind: ReleaseKind, val items: List<MediaItem>, val sort: SortChoice = SortChoice(kind.sorts, kind.sorts.default))

enum class AlbumKind { ALBUM, EP, SINGLE, LIVE, COMPILATION, SOUNDTRACK }

/* Null while it is not known. A music service can list an album as `unknown`, and the server's short form of one has no
   type at all, where the full album turns out to be an EP: so neither may be called an album. */
fun knownAlbumKindOf(albumType: String?): AlbumKind? = AlbumKind.entries.firstOrNull { it.name.lowercase() == albumType }

/* Compilations, live albums, soundtracks and those whose kind is not known stay with the albums, so nothing disappears. */
fun releaseKindOf(albumType: String?): ReleaseKind = when (knownAlbumKindOf(albumType)) {
    AlbumKind.EP -> ReleaseKind.EP
    AlbumKind.SINGLE -> ReleaseKind.SINGLE
    else -> ReleaseKind.ALBUM
}

/* `popular` are the artist's top tracks. "Most popular" is CasaAmp's own order: the releases that hold more of them
   first. No server sorts an artist's releases by popularity, so without a top track on any of them it is not offered. */
fun releaseSections(
    albums: List<MediaItem>,
    popular: List<MediaItem> = emptyList(),
    orderOf: (SortSection) -> SortOrder = SortSection::default,
): List<ReleaseSection> {
    val byKind = albums.groupBy { releaseKindOf(it.albumType) }
    val popularTracks = popular.flatMap(albums::holding).groupingBy { it.uri }.eachCount()
    return ReleaseKind.entries.mapNotNull { kind ->
        val releases = byKind[kind] ?: return@mapNotNull null
        val options = kind.sorts.options.filter { it != SortOrder.MOST_POPULAR || popularTracks.isNotEmpty() }
        val order = orderOf(kind.sorts).takeIf { it in options } ?: kind.sorts.default
        ReleaseSection(kind, releases.releasesInOrder(order) { popularTracks[it.uri] ?: 0 }, SortChoice(kind.sorts, order, options))
    }
}

/* A track names its album without the type, so an album and a single of one name are told apart by their ids first. */
private fun List<MediaItem>.holding(track: MediaItem): List<MediaItem> {
    val album = track.album ?: return emptyList()
    return filter { it.isItem(album) }.ifEmpty {
        val named = NamedAlbum(album)
        filter { NamedAlbum(it).isSameAs(named) }
    }
}

/* A release a provider lists that is not in the library is told apart by its source. */
fun releaseSourceOf(release: MediaItem, providers: ProviderNames): ProviderSource? =
    release.provider.takeIf { it != LIBRARY }?.let(providers::sourceOf)

/* The library's albums, then each provider's that are not already shown. A provider album is the library's when
   a library album maps to it (how the server resolves a provider item to its library item); across providers two
   albums are one when their types, names and versions match and their years do not differ (the core of the
   server's `compare_album`, without the external ids and track lists the listings do not carry). */
fun mergeArtistAlbums(library: List<MediaItem>, providerListings: List<List<MediaItem>>): List<MediaItem> =
    providerListings.flatten().map(::NamedAlbum).fold(library.map(::NamedAlbum)) { shown, candidate ->
        if (shown.any { it.isSameAs(candidate) }) shown else shown + candidate
    }.map { it.item }

fun albumsNotAmong(known: List<MediaItem>, albums: List<MediaItem>): List<MediaItem> =
    mergeArtistAlbums(known, listOf(albums)).drop(known.size)

private fun MediaItem.isItem(other: MediaItem): Boolean =
    uri == other.uri || providerMappings.any { it.providerInstance == other.provider && it.itemId == other.itemId }

/* Keeps the key of its name, which costs too much to work out for every comparison. */
private class NamedAlbum(val item: MediaItem) {
    private val nameKey by lazy(LazyThreadSafetyMode.NONE) { albumNameKey(item.name) }

    fun isSameAs(other: NamedAlbum): Boolean = item.isItem(other.item) || (item.mayBe(other.item) && nameKey == other.nameKey)

    private fun MediaItem.mayBe(other: MediaItem) =
        (albumType == null || other.albumType == null || albumType == other.albumType) &&
            version.equals(other.version, ignoreCase = true) &&
            (year == null || other.year == null || year == other.year)
}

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
