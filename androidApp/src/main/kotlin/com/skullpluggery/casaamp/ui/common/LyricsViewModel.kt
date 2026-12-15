package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

private class Answer(val lyrics: Lyrics, val known: Boolean)

/* `lyrics` is None while a track's lyrics load. `hasLyrics` keeps the previous track's answer until the new
   one arrives, so now playing changes its arrangement at most once per track and never twice. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModel(
    nowPlaying: Flow<NowPlaying?>,
    fetch: suspend (itemId: String, provider: String) -> Lyrics,
) : ViewModel() {
    private val answers: StateFlow<Answer> = nowPlaying
        .map { it?.trackRef }
        .distinctUntilChanged()
        .transformLatest { ref ->
            if (ref == null) {
                emit(Answer(Lyrics.None, known = true))
            } else {
                emit(Answer(Lyrics.None, known = false))
                emit(Answer(fetch(ref.first, ref.second), known = true))
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Answer(Lyrics.None, known = true))

    val lyrics: StateFlow<Lyrics> = answers.map { it.lyrics }.stateIn(viewModelScope, SharingStarted.Eagerly, Lyrics.None)

    val hasLyrics: StateFlow<Boolean> = answers
        .filter { it.known }
        .map { it.lyrics != Lyrics.None }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
}
