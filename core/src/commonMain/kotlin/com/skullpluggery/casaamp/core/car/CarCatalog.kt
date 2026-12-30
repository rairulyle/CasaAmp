package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.library.artistTracksInOrder
import com.skullpluggery.casaamp.core.library.releaseSections
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.prefs.AccountChoices
import com.skullpluggery.casaamp.core.providers.ProviderNames
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/* A car shows a list as a whole, without pages of its own, and only a part of a long one. */
const val CAR_LIST_LENGTH = 100

/* A music service can fill a shelf with hundreds. */
private const val SHELF_LENGTH = 12

private val carKinds = listOf(
    LibraryKind.PLAYLISTS, LibraryKind.ALBUMS, LibraryKind.ARTISTS, LibraryKind.RADIO, LibraryKind.AUDIOBOOKS, LibraryKind.PODCASTS,
)

private val ReleaseKind.group: CarGroup
    get() = when (this) {
        ReleaseKind.ALBUM -> CarGroup.ALBUMS
        ReleaseKind.EP -> CarGroup.EPS
        ReleaseKind.SINGLE -> CarGroup.SINGLES
    }

private fun groupOf(type: MediaType): CarSection? = when (type) {
    MediaType.ARTIST -> CarGroup.ARTISTS
    MediaType.ALBUM -> CarGroup.ALBUMS
    MediaType.TRACK -> CarGroup.TRACKS
    MediaType.PLAYLIST -> CarGroup.PLAYLISTS
    MediaType.RADIO -> CarGroup.RADIO
    MediaType.AUDIOBOOK -> CarGroup.AUDIOBOOKS
    MediaType.PODCAST, MediaType.PODCAST_EPISODE -> CarGroup.PODCASTS
    MediaType.GENRE, MediaType.FOLDER, MediaType.UNKNOWN -> null
}?.let(CarSection::Of)

/* Null for what a car cannot open or play. */
internal fun carItemOf(item: MediaItem, section: CarSection? = null, page: CarNode.Page? = null): CarItem? {
    if (!item.available || !item.isPlayable) return null
    val node = when (item.mediaType) {
        MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST_EPISODE, MediaType.AUDIOBOOK ->
            CarNode.Play(item.uri, item.mediaType, item.name, item.byline, page?.copy(from = 0))
        MediaType.ARTIST, MediaType.ALBUM, MediaType.PLAYLIST, MediaType.GENRE, MediaType.PODCAST ->
            CarNode.Page(item.mediaType, item.itemId, item.provider, item.uri, item.name)
        MediaType.FOLDER, MediaType.UNKNOWN -> return null
    }
    return CarItem(node, item.name, item.byline, item.art, section)
}

fun carResultsOf(results: SearchResults): List<CarItem> =
    with(results) { listOf(artists, albums, tracks, playlists, radio, audiobooks, podcasts) }
        .flatten().mapNotNull { carItemOf(it, groupOf(it.mediaType)) }

/* What a car lists at each place, from the same lists and in the same order as the app's own screens. */
class CarCatalog(
    private val library: LibraryRepository,
    private val providers: () -> ProviderNames,
    private val choices: () -> AccountChoices,
) {
    suspend fun children(of: CarNode.Folder): List<CarItem> = when (of) {
        CarNode.Root -> carTabs.map(::CarItem)
        CarNode.Home -> home()
        CarNode.Library -> library.offeredKinds().let { offered -> carKinds.filter { it in offered }.map { CarItem(CarNode.Kind(it)) } }
        is CarNode.Kind -> kind(of)
        is CarNode.Page -> page(of)
    }

    suspend fun search(query: String): SearchResults = library.search(query)

    /* As `playOnPage` takes them. */
    suspend fun listedOn(page: CarNode.Page): List<String> = popularOf(page).map { it.uri }

    /* The shelves come together, as a car counts each change of a list as another step of the driver. One that fails is left out. */
    private suspend fun home(): List<CarItem> = coroutineScope {
        library.homeRowsReader()()
            .map { row -> async { attempt { library.rowItems(row) }?.items.orEmpty().take(SHELF_LENGTH).mapNotNull { carItemOf(it, CarSection.Named(row.name)) } } }
            .awaitAll()
            .flatten()
    }

    private suspend fun kind(node: CarNode.Kind): List<CarItem> {
        val page = library.library(node.kind, node.from, CAR_LIST_LENGTH, choices().sort(node.kind.sorts))
        val more = CarItem(node.copy(from = node.from + page.rawSize)).takeIf { page.rawSize == CAR_LIST_LENGTH }
        return page.items.mapNotNull { carItemOf(it) } + listOfNotNull(more)
    }

    private suspend fun page(node: CarNode.Page): List<CarItem> = when (node.type) {
        MediaType.ARTIST -> artist(node)
        MediaType.ALBUM -> node.part(library.albumTracks(node.itemId, node.provider))
        MediaType.PLAYLIST -> node.part(library.playlistTracks(node.itemId, node.provider))
        MediaType.PODCAST -> node.part(library.podcastEpisodes(node.itemId, node.provider))
        MediaType.GENRE -> library.genreShelves(node.itemId, node.provider).flatMap { shelf -> shelf.items.mapNotNull { carItemOf(it, groupOf(shelf.type)) } }
        else -> emptyList()
    }

    private fun CarNode.Page.part(all: List<MediaItem>): List<CarItem> {
        val end = from + CAR_LIST_LENGTH
        val more = CarItem(copy(from = end)).takeIf { all.size > end }
        return all.drop(from).take(CAR_LIST_LENGTH).mapNotNull { carItemOf(it, page = this) } + listOfNotNull(more)
    }

    private suspend fun artist(node: CarNode.Page): List<CarItem> = coroutineScope {
        val popular = async { attempt { popularOf(node) }.orEmpty() }
        val releases = library.artistReleases(
            node.itemId,
            node.provider,
            { attempt { library.item(MediaType.ARTIST, node.itemId, node.provider) } },
            providers()::listsArtistAlbums,
        )
        val sections = releaseSections(releases.all, popular.await(), choices()::sort)
        popular.await().mapNotNull { carItemOf(it, CarSection.Of(CarGroup.POPULAR), node) } +
            sections.flatMap { section -> section.items.mapNotNull { carItemOf(it, CarSection.Of(section.kind.group)) } }.take(CAR_LIST_LENGTH)
    }

    private suspend fun popularOf(node: CarNode.Page): List<MediaItem> {
        val found = library.artistTopTracks(node.itemId, node.provider)
        return found.tracks.artistTracksInOrder(choices().sort(found.kind.sorts))
    }
}
