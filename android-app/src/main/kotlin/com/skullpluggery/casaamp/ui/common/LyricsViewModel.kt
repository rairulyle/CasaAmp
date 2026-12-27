package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

private class Answer(val lyrics: Lyrics, val known: Boolean)

/* Item ids are a server's own database ids, so the same pair on another server is another track. */
private data class LyricsKey(val server: String, val itemId: String, val provider: String)

/* `lyrics` is None while a track's lyrics load, while lyrics are switched off and while signed out (`server`
   is then empty); a change cancels the fetch it replaces. `hasLyrics` keeps the previous track's answer until
   the new one arrives, so now playing changes its arrangement at most once per track. Only lyrics that could not
   be asked for, which counts as none, are asked for again on the next connection. */
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsViewModel(
    nowPlaying: Flow<NowPlaying?>,
    server: Flow<String>,
    showLyrics: Flow<Boolean>,
    private val newConnections: () -> Flow<Int>,
    private val fetch: suspend (itemId: String, provider: String) -> Lyrics?,
) : ViewModel() {
    private val answers: StateFlow<Answer> = combine(nowPlaying.map { it?.trackRef }, server, showLyrics) { ref, base, on ->
        ref?.takeIf { on && base.isNotEmpty() }?.let { LyricsKey(base, it.first, it.second) }
    }
        .distinctUntilChanged()
        .transformLatest { key ->
            if (key == null) {
                emit(Answer(Lyrics.None, known = true))
            } else {
                emit(Answer(Lyrics.None, known = false))
                emitLyrics(key)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Answer(Lyrics.None, known = true))

    val lyrics: StateFlow<Lyrics> = answers.map { it.lyrics }.stateIn(viewModelScope, SharingStarted.Eagerly, Lyrics.None)

    val hasLyrics: StateFlow<Boolean> = answers
        .filter { it.known }
        .map { it.lyrics != Lyrics.None }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private tailrec suspend fun FlowCollector<Answer>.emitLyrics(key: LyricsKey) {
        // Taken before the fetch: the next connection can be there before the fetch has failed.
        val next = newConnections()
        val found = fetch(key.itemId, key.provider)
        emit(Answer(found ?: Lyrics.None, known = true))
        if (found != null) return
        next.first()
        emitLyrics(key)
    }
}
