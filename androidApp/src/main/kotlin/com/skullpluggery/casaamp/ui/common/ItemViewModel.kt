package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.newConnections
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private typealias Children = suspend (itemId: String, provider: String) -> List<MediaItem>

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
    private val artistAlbums: Children,
    private val artistTracks: Children,
    private val playlistTracks: Children,
    sessionState: StateFlow<SessionState>,
) : ViewModel() {
    constructor(destination: Destination.Item, library: LibraryRepository, session: MaSession) : this(
        destination = destination,
        loadItem = library::item,
        albumTracks = library::albumTracks,
        artistAlbums = library::artistAlbums,
        artistTracks = library::artistTracks,
        playlistTracks = library::playlistTracks,
        sessionState = session.state,
    )

    private val isArtist = destination.mediaType == MediaType.ARTIST

    private val _header = MutableStateFlow(destination.toMediaItem())
    val header: StateFlow<MediaItem> = _header.asStateFlow()

    private val _tracks = MutableStateFlow<Loadable<List<MediaItem>>>(Loadable.Loading)
    val tracks: StateFlow<Loadable<List<MediaItem>>> = _tracks.asStateFlow()

    private val _albums = MutableStateFlow<Loadable<List<MediaItem>>>(if (isArtist) Loadable.Loading else Loadable.Ready(emptyList()))
    val albums: StateFlow<Loadable<List<MediaItem>>> = _albums.asStateFlow()

    private val loadTracks: Children? = when (destination.mediaType) {
        MediaType.ALBUM -> albumTracks
        MediaType.ARTIST -> artistTracks
        MediaType.PLAYLIST -> playlistTracks
        else -> null
    }

    private var headerJob: Job? = null
    private var headerLoaded = false

    init {
        loadHeader()
        loadTracks?.let { loadInto(_tracks, it) } ?: run { _tracks.value = Loadable.Ready(emptyList()) }
        if (isArtist) loadAlbums()
        viewModelScope.launch { sessionState.newConnections().collect { retry() } }
    }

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
            }
        }
    }

    private fun loadAlbums() = loadInto(_albums, artistAlbums)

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
