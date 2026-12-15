package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class HeroViewModel(library: LibraryRepository, session: MaSession, speaker: SelectedSpeaker) : ViewModel() {
    val focused = FocusedItem(
        scope = viewModelScope,
        artUrl = { image, size -> artworkUrl(session.state.value.baseUrl, image, size) },
        firstTrackArt = { playlist -> library.firstPlaylistTracks(playlist.itemId, playlist.provider).firstNotNullOfOrNull { it.art } },
    )

    init {
        viewModelScope.launch { speaker.nowPlaying.map { it?.hero() }.distinctUntilChanged().collect(focused::playing) }
        viewModelScope.launch { session.state.map { it is SessionState.SignedOut }.distinctUntilChanged().filter { it }.collect { focused.forget() } }
    }
}
