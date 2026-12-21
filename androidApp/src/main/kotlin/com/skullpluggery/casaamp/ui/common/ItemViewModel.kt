package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.AlbumSort
import com.skullpluggery.casaamp.core.library.ArtistTracks
import com.skullpluggery.casaamp.core.library.ArtistTracksKind
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.ReleaseSection
import com.skullpluggery.casaamp.core.library.releaseSections
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private typealias Children = suspend (itemId: String, provider: String) -> List<MediaItem>

private typealias Releases = suspend (itemId: String, provider: String, artist: suspend () -> MediaItem?, listsArtistAlbums: (String) -> Boolean) -> List<MediaItem>

private fun Destination.Item.toMediaItem() = MediaItem(
    itemId = itemId,
    provider = provider,
    name = name,
    uri = uri,
    mediaType = mediaType,
    image = artProxyId?.let { MediaImage(proxyId = it) },
)

class ItemViewModel(
    private val destination: Destination.Item,
    private val loadItem: suspend (MediaType, String, String) -> MediaItem,
    private val albumTracks: Children,
    private val artistReleases: Releases,
    private val artistTopTracks: suspend (itemId: String, provider: String) -> ArtistTracks,
    private val playlistTracks: Children,
    private val listsArtistAlbums: (String) -> Boolean,
    val albumSort: StateFlow<AlbumSort>,
    private val chooseAlbumSort: (AlbumSort) -> Unit,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(
        destination: Destination.Item,
        library: LibraryRepository,
        providers: ProvidersRepository,
        preferences: Preferences,
        session: MaSession,
    ) : this(
        destination = destination,
        loadItem = library::item,
        albumTracks = library::albumTracks,
        artistReleases = library::artistReleases,
        artistTopTracks = library::artistTopTracks,
        playlistTracks = library::playlistTracks,
        listsArtistAlbums = { providers.names.value.listsArtistAlbums(it) },
        albumSort = preferences.albumSort,
        chooseAlbumSort = preferences::setAlbumSort,
        sessionState = session.state,
    )

    private val isArtist = destination.mediaType == MediaType.ARTIST

    private val _header = MutableStateFlow(destination.toMediaItem())
    val header: StateFlow<MediaItem> = _header.asStateFlow()

    private val _tracks = MutableStateFlow<Loadable<List<MediaItem>>>(Loadable.Loading)
    val tracks: StateFlow<Loadable<List<MediaItem>>> = _tracks.asStateFlow()

    /* An artist's tracks are its top tracks, or its own when the server has none; null until a load says which. */
    private val _tracksKind = MutableStateFlow<ArtistTracksKind?>(null)
    val tracksKind: StateFlow<ArtistTracksKind?> = _tracksKind.asStateFlow()

    private val _albums = MutableStateFlow<Loadable<List<MediaItem>>>(if (isArtist) Loadable.Loading else Loadable.Ready(emptyList()))
    val albums: StateFlow<Loadable<List<MediaItem>>> = _albums.asStateFlow()

    /* Re-sorting never asks the server again. */
    val releases: StateFlow<Loadable<List<ReleaseSection>>> = combine(_albums, albumSort) { albums, sort ->
        when (albums) {
            is Loadable.Ready -> Loadable.Ready(releaseSections(albums.value, sort))
            Loadable.Loading -> Loadable.Loading
            Loadable.Failed -> Loadable.Failed
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, if (isArtist) Loadable.Loading else Loadable.Ready(emptyList()))

    private val loadTracks: Children? = when (destination.mediaType) {
        MediaType.ALBUM -> albumTracks
        MediaType.ARTIST -> { itemId, provider ->
            artistTopTracks(itemId, provider).also { _tracksKind.value = it.kind }.tracks
        }
        MediaType.PLAYLIST -> playlistTracks
        else -> null
    }

    private var headerJob: Job? = null
    private var headerLoaded = false
    private var albumsWithoutHeader = false

    init {
        loadHeader()
        loadTracks?.let { loadInto(_tracks, it) } ?: run { _tracks.value = Loadable.Ready(emptyList()) }
        if (isArtist) loadAlbums()
        viewModelScope.launch { sessionState.newConnections().collect { retry() } }
    }

    fun setAlbumSort(sort: AlbumSort) = chooseAlbumSort(sort)

    fun retry() {
        if (!headerLoaded && headerJob?.isActive != true) loadHeader()
        if (_tracks.value == Loadable.Failed) loadTracks?.let { loadInto(_tracks, it) }
        if (_albums.value == Loadable.Failed) loadAlbums()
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
    private fun loadAlbums() = loadInto(_albums) { itemId, provider ->
        artistReleases(
            itemId,
            provider,
            {
                headerJob?.join()
                albumsWithoutHeader = !headerLoaded
                _header.value.takeIf { headerLoaded }
            },
            listsArtistAlbums,
        )
    }

    private fun loadInto(target: MutableStateFlow<Loadable<List<MediaItem>>>, children: Children) {
        target.value = Loadable.Loading
        viewModelScope.launch {
            target.value = attempt { children(destination.itemId, destination.provider) }?.let { Loadable.Ready(it) } ?: Loadable.Failed
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
