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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

/* Lyrics with the track they belong to. `present` is whether it has any: until that is known, the answer for the track
   before, so now playing changes its arrangement at most once per track. `before` are that track's, for a screen that has
   not come to this one yet. */
data class TrackLyrics(val trackRef: Pair<String, String>?, val lyrics: Lyrics, val present: Boolean, private val before: TrackLyrics? = null) {
    fun of(track: NowPlaying?): TrackLyrics = listOfNotNull(this, before).firstOrNull { it.trackRef == track?.trackRef } ?: copy(lyrics = Lyrics.None)
}

/* Item ids are a server's own database ids, so the same pair on another server is another track. */
private data class LyricsKey(val server: String, val itemId: String, val provider: String)

private val noLyrics = TrackLyrics(null, Lyrics.None, present = false)

private data class ShiftKey(val accountId: String, val itemId: String, val provider: String)

/* `lyrics` is None while a track's lyrics load, while lyrics are switched off and while signed out (`server`
   is then empty); a change cancels the fetch it replaces. Only lyrics that
   could not be asked for, which counts as none, are asked for again on the next connection. */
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
    private var last = noLyrics

    val lyrics: StateFlow<TrackLyrics> = combine(nowPlaying.map { it?.trackRef }, server, showLyrics) { ref, base, on ->
        ref?.takeIf { on && base.isNotEmpty() }?.let { LyricsKey(base, it.first, it.second) }
    }
        .distinctUntilChanged()
        .transformLatest { key -> if (key == null) emit(noLyrics) else emitLyrics(key) }
        .onEach { last = it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLyrics)

    private val shifted: StateFlow<ShiftKey?> = combine(nowPlaying.map { it?.trackRef }, accountId) { ref, account ->
        ref?.takeIf { account.isNotEmpty() }?.let { ShiftKey(account, it.first, it.second) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val shiftMs: StateFlow<Int> = shifted
        .flatMapLatest { key -> if (key == null) flowOf(0) else preferences.choices(key.accountId).map { it.lyricsShift(key.itemId, key.provider) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    fun stepShift(later: Boolean) {
        shifted.value?.let { key -> preferences.update(key.accountId) { it.withLyricsStep(key.itemId, key.provider, later) } }
    }

    fun resetShift() {
        shifted.value?.let { key -> preferences.update(key.accountId) { it.withoutLyricsShift(key.itemId, key.provider) } }
    }

    private suspend fun FlowCollector<TrackLyrics>.emitLyrics(key: LyricsKey) {
        val before = last.copy(before = null)
        val loading = TrackLyrics(key.itemId to key.provider, Lyrics.None, before.present, before)
        emit(loading)
        emitAnswer(key, loading)
    }

    private tailrec suspend fun FlowCollector<TrackLyrics>.emitAnswer(key: LyricsKey, loading: TrackLyrics) {
        // Taken before the fetch: the next connection can be there before the fetch has failed.
        val next = newConnections()
        val found = fetch(key.itemId, key.provider)
        emit(loading.copy(lyrics = found ?: Lyrics.None, present = found != null && found != Lyrics.None))
        if (found != null) return
        next.first()
        emitAnswer(key, loading)
    }
}
