package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.prefs.AccountPreferences
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/* Lyrics with the track they belong to. */
data class TrackLyrics(val trackRef: Pair<String, String>?, val lyrics: Lyrics) {
    fun of(track: NowPlaying?): Lyrics = lyrics.takeIf { track?.trackRef == trackRef } ?: Lyrics.None
}

private class Answer(val lyrics: TrackLyrics, val known: Boolean)

/* Item ids are a server's own database ids, so the same pair on another server is another track. */
private data class LyricsKey(val server: String, val itemId: String, val provider: String) {
    fun answer(lyrics: Lyrics, known: Boolean) = Answer(TrackLyrics(itemId to provider, lyrics), known)
}

private val noAnswer = Answer(TrackLyrics(null, Lyrics.None), known = true)

private data class ShiftKey(val accountId: String, val itemId: String, val provider: String)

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
    accountId: Flow<String>,
    private val preferences: AccountPreferences,
) : ViewModel() {
    private val answers: StateFlow<Answer> = combine(nowPlaying.map { it?.trackRef }, server, showLyrics) { ref, base, on ->
        ref?.takeIf { on && base.isNotEmpty() }?.let { LyricsKey(base, it.first, it.second) }
    }
        .distinctUntilChanged()
        .transformLatest { key ->
            if (key == null) {
                emit(noAnswer)
            } else {
                emit(key.answer(Lyrics.None, known = false))
                emitLyrics(key)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, noAnswer)

    val lyrics: StateFlow<TrackLyrics> = answers.map { it.lyrics }.stateIn(viewModelScope, SharingStarted.Eagerly, noAnswer.lyrics)

    val hasLyrics: StateFlow<Boolean> = answers
        .filter { it.known }
        .map { it.lyrics.lyrics != Lyrics.None }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val shifted: StateFlow<ShiftKey?> = combine(nowPlaying.map { it?.trackRef }, accountId) { ref, account ->
        ref?.takeIf { account.isNotEmpty() }?.let { ShiftKey(account, it.first, it.second) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val shiftMs: StateFlow<Int> = shifted
        .flatMapLatest { key -> if (key == null) flowOf(0) else preferences.choices(key.accountId).map { it.lyricsShift(key.itemId, key.provider) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun stepShift(later: Boolean) {
        shifted.value?.let { key -> preferences.update(key.accountId) { it.withLyricsStep(key.itemId, key.provider, later) } }
    }

    private tailrec suspend fun FlowCollector<Answer>.emitLyrics(key: LyricsKey) {
        // Taken before the fetch: the next connection can be there before the fetch has failed.
        val next = newConnections()
        val found = fetch(key.itemId, key.provider)
        emit(key.answer(found ?: Lyrics.None, known = true))
        if (found != null) return
        next.first()
        emitLyrics(key)
    }
}
