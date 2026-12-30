/*
 * Contains behavior adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, directory app/src/main/kotlin/com/mochyy/mochymusic/car/, files CarLyrics.kt and
 * CarLyricsPlayer.kt (when the line that is sung shows on the player of a car), licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026; the rest is CasaAmp's own.
 */
package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.lyrics.Lyrics
import com.skullpluggery.casaamp.core.lyrics.LyricsBrief
import com.skullpluggery.casaamp.core.lyrics.dueMs
import com.skullpluggery.casaamp.core.lyrics.lineSeekSeconds
import com.skullpluggery.casaamp.core.lyrics.lyricsBriefAt
import com.skullpluggery.casaamp.core.playback.NowPlaying
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration.Companion.milliseconds

/* The position can be moved without a word, so it is looked at again now and then. */
private const val LONGEST_LOOK_MS = 1_000L
private const val SHORTEST_LOOK_MS = 100L

/* `lyrics` is null while they load. */
data class CarSong(val track: Pair<String, String>, val title: String, val duration: Int, val lyrics: Lyrics?, val shiftMs: Int = 0) {
    private val timed = (lyrics as? Lyrics.Synced)?.lines.orEmpty()

    /* A row's own line in the lyrics; breaks have no words and so no row. */
    private val rowLines = timed.indices.filter { timed[it].text.isNotBlank() }

    val rows: List<String> = when (lyrics) {
        is Lyrics.Synced -> rowLines.map { timed[it].text }
        is Lyrics.Plain -> lyrics.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        Lyrics.None, null -> emptyList()
    }

    val isTimed: Boolean get() = timed.isNotEmpty()

    /** Null in a break, and in lyrics without times. */
    fun rowAt(positionMs: Long): Int? =
        (lyrics as? Lyrics.Synced)?.let { lyricsBriefAt(it, positionMs, shiftMs) as? LyricsBrief.Line }?.let { rowLines.indexOf(it.index) }?.takeIf { it >= 0 }

    fun seekSeconds(row: Int): Int = lineSeekSeconds(timed, rowLines[row], shiftMs, duration)

    internal fun nextLookMs(positionMs: Long): Long =
        (timed.firstOrNull { it.dueMs(shiftMs) > positionMs }?.let { it.dueMs(shiftMs) - positionMs } ?: LONGEST_LOOK_MS).coerceIn(SHORTEST_LOOK_MS, LONGEST_LOOK_MS)
}

/* The words of what this device plays, for a car. */
@OptIn(ExperimentalCoroutinesApi::class)
class CarLyrics(
    nowPlaying: Flow<NowPlaying?>,
    private val position: () -> Double,
    private val fetch: suspend (itemId: String, provider: String) -> Lyrics?,
    private val shiftMs: (itemId: String, provider: String) -> Int,
) {
    /* Null where there can be none, as for a book or a station. */
    val song: Flow<CarSong?> = nowPlaying
        .map { now -> now?.takeIf { it.canHaveLyrics }?.let { playing -> playing.trackRef?.let { CarSong(it, playing.title, playing.duration ?: 0, lyrics = null) } } }
        .distinctUntilChanged()
        .transformLatest { song ->
            emit(song)
            if (song != null) {
                val (itemId, provider) = song.track
                emit(song.copy(lyrics = fetch(itemId, provider) ?: Lyrics.None, shiftMs = shiftMs(itemId, provider)))
            }
        }

    /* The row that is sung in `song`. */
    fun sungRow(song: CarSong): Flow<Int?> = flow {
        while (true) {
            val at = (position() * 1_000).toLong()
            emit(song.rowAt(at))
            if (!song.isTimed) return@flow
            delay(song.nextLookMs(at).milliseconds)
        }
    }.distinctUntilChanged()

    /* The line that is sung now, null where there is none. */
    val line: Flow<String?> = song.transformLatest { song ->
        if (song == null) emit(null) else sungRow(song).collect { row -> emit(row?.let(song.rows::get)) }
    }.distinctUntilChanged()
}
