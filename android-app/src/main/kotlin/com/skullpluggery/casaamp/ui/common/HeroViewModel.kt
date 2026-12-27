package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.AlbumQualities
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.providers.ProvidersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.accountEnds
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.theme.forgetArtwork
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class HeroViewModel(
    library: LibraryRepository,
    session: MaSession,
    speaker: SelectedSpeaker,
    providers: ProvidersRepository,
    albumQualities: AlbumQualities,
) : ViewModel() {
    val focused = FocusedItem(
        scope = viewModelScope,
        artUrl = { image, size -> artworkUrl(session.state.value.baseUrl, image, size) },
        firstTrackArt = { playlist -> playlistArtOf(library.firstPlaylistTracks(playlist.itemId, playlist.provider)) },
        quality = { item -> heroQualityOf(item, providers.names.value) },
        albumQuality = albumQualities::of,
    )

    init {
        viewModelScope.launch { speaker.nowPlaying.map { it?.hero() }.distinctUntilChanged().collect(focused::playing) }
        viewModelScope.launch {
            accountEnds(session.state, session.accounts).collect {
                focused.forget()
                forgetArtwork()
            }
        }
    }
}
