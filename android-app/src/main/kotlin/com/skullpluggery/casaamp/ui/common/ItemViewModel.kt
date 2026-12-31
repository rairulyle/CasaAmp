package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.api.isNotFound
import com.skullpluggery.casaamp.core.library.AlbumRows
import com.skullpluggery.casaamp.core.library.ArtistReleases
import com.skullpluggery.casaamp.core.library.ArtistTracks
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.GenreShelf
import com.skullpluggery.casaamp.core.library.LIBRARY
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.Outdated
import com.skullpluggery.casaamp.core.library.ReleaseKind
import com.skullpluggery.casaamp.core.library.ReleaseSection
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.core.library.TrackRows
import com.skullpluggery.casaamp.core.library.after
import com.skullpluggery.casaamp.core.library.changesPageOf
import com.skullpluggery.casaamp.core.library.followLibrary
import com.skullpluggery.casaamp.core.library.albumsNotAmong
import com.skullpluggery.casaamp.core.library.artistTracksInOrder
import com.skullpluggery.casaamp.core.library.releaseSections
import com.skullpluggery.casaamp.core.library.sourceChoiceOf
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.isSpoken
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.isOn
import com.skullpluggery.casaamp.core.prefs.AccountChoices
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private typealias Children = suspend (itemId: String, provider: String) -> List<MediaItem>

private typealias Releases = suspend (itemId: String, provider: String, artist: suspend () -> MediaItem?, listsArtistAlbums: (String) -> Boolean) -> ArtistReleases

private fun Destination.Item.toMediaItem() = MediaItem(
    itemId = itemId,
    provider = provider,
    name = name,
    uri = uri,
    mediaType = mediaType,
    image = artProxyId?.let { MediaImage(proxyId = it) },
    totalEpisodes = totalEpisodes,
)

/* The library's id of an item names nothing once the item has left the library; a service's still does. */
internal fun LibraryChange.endsPageOf(page: Destination.Item): Boolean =
    this is LibraryChange.Removed && page.provider == LIBRARY && item.provider == LIBRARY && item.itemId == page.itemId && item.mediaType == page.mediaType

private fun ArtistReleases.sourceChoice(names: ProviderNames, chosen: AccountChoices) = sourceChoiceOf(sources(names), chosen.artistSource)

private val savedAfter = 2.seconds

class ItemViewModel(
    private val destination: Destination.Item,
    private val loadItem: suspend (MediaType, String, String) -> MediaItem,
    private val albumTracks: Children,
    private val loadAlbumRows: suspend (album: MediaItem, listsArtistAlbums: (String) -> Boolean) -> AlbumRows,
    private val loadTrackRows: suspend (track: MediaItem) -> TrackRows,
    private val artistReleases: Releases,
    private val artistTopTracks: suspend (itemId: String, provider: String) -> ArtistTracks,
    private val playlistTracks: Children,
    private val podcastEpisodes: Children,
    private val appearsOn: Children,
    private val similarArtists: Children,
    private val genreShelves: suspend (itemId: String, provider: String) -> List<GenreShelf>,
    private val providers: StateFlow<ProviderNames>,
    choices: Flow<AccountChoices>,
    private val storeOrder: (SortSection, SortOrder) -> Unit,
    private val storeSource: (String?) -> Unit,
    sessionState: StateFlow<SessionState>,
    changes: Flow<LibraryChange> = emptyFlow(),
) : ViewModel() {
    constructor(
        destination: Destination.Item,
        library: LibraryRepository,
        providers: ProvidersRepository,
        preferences: AccountPreferences,
        session: MaSession,
        changes: Flow<LibraryChange>,
        accountId: String = session.accountId,
    ) : this(
        destination = destination,
        loadItem = library::item,
        albumTracks = library::albumTracks,
        loadAlbumRows = library::albumRows,
        loadTrackRows = library::trackRows,
        artistReleases = library::artistReleases,
        artistTopTracks = library::artistTopTracks,
        playlistTracks = library::playlistTracks,
        podcastEpisodes = library::podcastEpisodes,
        appearsOn = library::appearsOn,
        similarArtists = library::similarArtists,
        genreShelves = library::genreShelves,
        providers = providers.names,
        choices = preferences.choices(accountId),
        storeOrder = { section, order -> preferences.update(accountId) { it.withSort(section, order) } },
        storeSource = { source -> preferences.update(accountId) { it.copy(artistSource = source) } },
        sessionState = session.state,
        changes = changes,
    )

    private val isArtist = destination.mediaType == MediaType.ARTIST
    private val hasExtras = isArtist || destination.mediaType == MediaType.ALBUM || destination.mediaType == MediaType.TRACK

    private val _gone = MutableStateFlow(false)

    /** Whether the library's item that this page is of is there no more. */
    val gone: StateFlow<Boolean> = _gone.asStateFlow()

    private val _header = MutableStateFlow(destination.toMediaItem())
    val header: StateFlow<MediaItem> = _header.asStateFlow()

    /* An artist's tracks are its top tracks, or its own when the server has none; null until a load says which. */
    private val _tracksKind = MutableStateFlow<ArtistTracksKind?>(null)
    val tracksKind: StateFlow<ArtistTracksKind?> = _tracksKind.asStateFlow()

    /* As the server sent them. */
    private val _tracks = MutableStateFlow<Loadable<List<MediaItem>>>(Loadable.Loading)

    val tracksSort: StateFlow<SortChoice?> = combine(_tracksKind, choices) { kind, chosen ->
        kind?.let { SortChoice(it.sorts, chosen.sort(it.sorts)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val tracks: StateFlow<Loadable<List<MediaItem>>> = combine(_tracks, tracksSort) { tracks, sort ->
        if (tracks is Loadable.Ready && sort != null) Loadable.Ready(tracks.value.artistTracksInOrder(sort.order)) else tracks
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Loadable.Loading)

    private val _albums = MutableStateFlow<Loadable<ArtistReleases>>(if (isArtist) Loadable.Loading else Loadable.Ready(ArtistReleases(emptyList())))

    /* One choice for every release section of every artist. */
    val source: StateFlow<SourceChoice> = combine(_albums, providers, choices) { albums, names, chosen ->
        (albums as? Loadable.Ready)?.value?.sourceChoice(names, chosen) ?: SourceChoice()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SourceChoice())

    /* Null until the first load has ended, whichever way. */
    private val popularTracks = _tracks.runningFold<Loadable<List<MediaItem>>, List<MediaItem>?>(null) { known, tracks ->
        when (tracks) {
            Loadable.Loading -> known
            Loadable.Failed -> emptyList()
            is Loadable.Ready -> tracks.value.takeIf { _tracksKind.value == ArtistTracksKind.POPULAR }.orEmpty()
        }
    }

    /* Re-sorting never asks the server again. An order that needs the top tracks waits for them: shelves shown in
       another order first would jump back to their start under the user. */
    val releases: StateFlow<Loadable<List<ReleaseSection>>> = combine(_albums, popularTracks, choices, providers) { albums, popular, chosen, names ->
        when (albums) {
            is Loadable.Ready -> when {
                popular == null && ReleaseKind.entries.any { chosen.sort(it.sorts) == SortOrder.MOST_POPULAR } -> Loadable.Loading
                else -> Loadable.Ready(releaseSections(albums.value.from(albums.value.sourceChoice(names, chosen).current), popular.orEmpty(), chosen::sort))
            }
            Loadable.Loading -> Loadable.Loading
            Loadable.Failed -> Loadable.Failed
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, if (isArtist) Loadable.Loading else Loadable.Ready(emptyList()))

    /* Null until they are known: the page shows nothing for them, and a new connection asks again. */
    private val _appearsOn = MutableStateFlow<List<MediaItem>?>(null)
    private val _similarArtists = MutableStateFlow<List<MediaItem>?>(null)

    val guestOn: StateFlow<List<MediaItem>> = combine(_appearsOn, _albums) { found, albums ->
        albumsNotAmong((albums as? Loadable.Ready)?.value?.all.orEmpty(), found.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val similar: StateFlow<List<MediaItem>> = _similarArtists.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _albumRows = MutableStateFlow(AlbumRows())
    val albumRows: StateFlow<AlbumRows> = _albumRows.asStateFlow()

    private val _trackRows = MutableStateFlow(TrackRows())
    val trackRows: StateFlow<TrackRows> = _trackRows.asStateFlow()

    private val _genre = MutableStateFlow<Loadable<List<GenreShelf>>?>(null)

    /** Null on the page of anything else. */
    val genre: StateFlow<Loadable<List<GenreShelf>>?> = _genre.asStateFlow()

    private val loadTracks: Children? = when (destination.mediaType) {
        MediaType.ALBUM -> albumTracks
        MediaType.ARTIST -> { itemId, provider ->
            artistTopTracks(itemId, provider).also { _tracksKind.value = it.kind }.tracks
        }
        MediaType.PLAYLIST -> playlistTracks
        MediaType.PODCAST -> podcastEpisodes
        else -> null
    }

    private var headerJob: Job? = null
    private var extrasJob: Job? = null
    private var headerLoaded = false
    private var albumsWithoutHeader = false
    private var shownBefore = false
    private var playedHere: String? = null

    init {
        loadHeader()
        loadTracks?.let { loadInto(_tracks, it) } ?: run { _tracks.value = Loadable.Ready(emptyList()) }
        if (isArtist) loadAlbums()
        if (hasExtras) loadExtras()
        if (destination.mediaType == MediaType.GENRE) loadGenre()
        viewModelScope.launch { sessionState.newConnections().collect { retry() } }
        viewModelScope.launch { followLibrary(changes, sessionState.newConnections(), ::follow, ::readAgain) }
    }

    private fun follow(change: LibraryChange): Outdated {
        val changesPage = change.changesPageOf(_header.value)
        if (change.endsPageOf(destination)) _gone.value = true
        _header.update { it.after(change) ?: it }
        _tracks.update { tracks -> tracks.map { it.after(change) } }
        _albums.update { albums -> albums.map { it.after(change) } }
        _genre.update { genre -> genre?.map { shelves -> shelves.map { it.after(change) }.filter { it.items.isNotEmpty() } } }
        listOf(_appearsOn, _similarArtists).forEach { shelf -> shelf.update { it?.after(change) } }
        _albumRows.update { it.after(change) }
        _trackRows.update { it.after(change) }
        return if (changesPage && !_gone.value) Outdated.YES else Outdated.NO
    }

    /* In place of what still shows. */
    private suspend fun readAgain() {
        try {
            _header.value = loadItem(destination.mediaType, destination.itemId, destination.provider)
            headerLoaded = true
        } catch (e: MaException) {
            if (e.isNotFound && destination.provider == LIBRARY) {
                _gone.value = true
                return
            }
        } catch (_: NotConnectedException) {
            return
        }
        coroutineScope {
            loadTracks?.let { load -> launch { readAgain(_tracks, load) } }
            if (isArtist) launch { readAgain(_albums, ::loadReleases) }
            if (_genre.value is Loadable.Ready) launch {
                attempt { genreShelves(destination.itemId, destination.provider) }?.let { _genre.value = Loadable.Ready(it) }
            }
        }
    }

    private suspend fun <T> readAgain(shown: MutableStateFlow<Loadable<T>>, load: suspend (itemId: String, provider: String) -> T) {
        if (shown.value is Loadable.Ready) attempt { load(destination.itemId, destination.provider) }?.let { shown.value = Loadable.Ready(it) }
    }

    fun sort(section: SortSection, order: SortOrder) = storeOrder(section, order)

    /* A stored source this artist is not on outlives choosing what already shows. */
    fun showSource(key: String?) {
        if (key != source.value.current?.key) storeSource(key)
    }

    /* What was listened to since the page was last on top is read anew. */
    fun shown() {
        if (shownBefore) readProgress()
        shownBefore = true
    }

    /* The server saves where an item was left when it is paused or gives way to another, a moment after it says so. */
    fun playingChanged(now: NowPlaying?) {
        val left = playedHere
        val items = (_tracks.value as? Loadable.Ready)?.value.orEmpty() + _header.value
        playedHere = now?.takeIf { it.isPlaying && destination.mediaType.isSpoken && items.any(it::isOn) }?.playingItem?.uri
        if (left == null || left == playedHere) return
        viewModelScope.launch {
            delay(savedAfter)
            readProgress()
        }
    }

    /* In place of what still shows. */
    private fun readProgress() {
        if (destination.mediaType.isSpoken) {
            if (headerJob?.isActive != true) loadHeader()
            loadTracks?.let { load -> viewModelScope.launch { readAgain(_tracks, load) } }
        }
    }

    fun retry() {
        if (!headerLoaded && headerJob?.isActive != true) loadHeader()
        if (_tracks.value == Loadable.Failed) loadTracks?.let { loadInto(_tracks, it) }
        if (_albums.value == Loadable.Failed) loadAlbums()
        if (hasExtras) loadExtras()
        if (_genre.value == Loadable.Failed) loadGenre()
    }

    private fun loadGenre() {
        _genre.value = Loadable.Loading
        viewModelScope.launch {
            _genre.value = attempt { genreShelves(destination.itemId, destination.provider) }?.let { Loadable.Ready(it) } ?: Loadable.Failed
        }
    }

    /* After everything else on the page: the server may have to ask music services. The header is the library's own
       item where there is one. */
    private fun loadExtras() {
        if (extrasJob?.isActive == true) return
        extrasJob = viewModelScope.launch {
            combine(_tracks, _albums) { tracks, albums -> tracks != Loadable.Loading && albums != Loadable.Loading }.first { it }
            headerJob?.join()
            when {
                isArtist -> loadArtistShelves(_header.value)
                !headerLoaded -> Unit
                destination.mediaType == MediaType.TRACK -> if (_trackRows.value == TrackRows()) _trackRows.value = loadTrackRows(_header.value)
                _albumRows.value == AlbumRows() -> _albumRows.value = loadAlbumRows(_header.value, providers.value::listsArtistAlbums)
            }
        }
    }

    private suspend fun loadArtistShelves(artist: MediaItem) = coroutineScope {
        listOf(_appearsOn to appearsOn, _similarArtists to similarArtists).filter { (shown) -> shown.value == null }.forEach { (shown, load) ->
            launch { shown.value = attempt { load(artist.itemId, artist.provider) } }
        }
    }

    private fun loadHeader() {
        headerJob = viewModelScope.launch {
            attempt { loadItem(destination.mediaType, destination.itemId, destination.provider) }?.let {
                _header.value = it
                headerLoaded = true
                if (albumsWithoutHeader && _albums.value is Loadable.Ready) loadAlbums()
            }
        }
    }

    /* The provider listings need the full artist, which is the header; without it only the item's own listing,
       read again with the rest once the header arrives. */
    private fun loadAlbums() = loadInto(_albums, ::loadReleases)

    private suspend fun loadReleases(itemId: String, provider: String) = artistReleases(
        itemId,
        provider,
        {
            headerJob?.join()
            albumsWithoutHeader = !headerLoaded
            _header.value.takeIf { headerLoaded }
        },
        providers.value::listsArtistAlbums,
    )

    private fun <T> loadInto(target: MutableStateFlow<Loadable<T>>, children: suspend (itemId: String, provider: String) -> T) {
        target.value = Loadable.Loading
        viewModelScope.launch {
            target.value = attempt { children(destination.itemId, destination.provider) }?.let { Loadable.Ready(it) } ?: Loadable.Failed
        }
    }
}
