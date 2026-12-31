package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlinx.coroutines.flow.collectLatest

/* Lets rows follow the first of them a moment later: each stands where the list was its own delay ago. A row that has only just
   scrolled into the list has no motion of its own to catch up with, so it is the list's way that is kept, and not the rows'. */
@Stable
internal class RowTrail(private val longestMs: Int) {
    private class Mark(val at: Long, val gone: Float)

    private val marks = ArrayDeque<Mark>()
    private var gone = 0f
    private var movedAt = 0L
    private var now by mutableLongStateOf(0L)
    var going by mutableStateOf(false)
        private set

    /* The row the others follow. It stays the same until all are there: another one would make them jump. */
    var lead = 0
        private set

    fun start(line: Int) {
        if (going) return
        lead = line
        going = true
    }

    fun moved(by: Float) {
        gone += by
    }

    /* Whether there is another frame to come. */
    fun frame(at: Long): Boolean {
        if (marks.lastOrNull()?.gone != gone) movedAt = at
        marks.addLast(Mark(at, gone))
        while (marks.size > 2 && marks[1].at <= at - longestMs) marks.removeFirst()
        now = at
        if (at - movedAt >= longestMs) {
            marks.clear()
            going = false
        }
        return going
    }

    /* How far below its place in the list a row of that delay is. */
    fun lag(delayMs: Int): Float {
        val at = now - delayMs
        if (delayMs == 0 || marks.isEmpty()) return 0f
        val next = marks.indexOfFirst { it.at > at }
        if (next < 0) return 0f
        if (next == 0) return gone - marks.first().gone
        val (from, to) = marks[next - 1] to marks[next]
        return gone - (from.gone + (to.gone - from.gone) * (at - from.at) / (to.at - from.at))
    }

    suspend fun run() = snapshotFlow { going }.collectLatest { if (it) while (withFrameMillis(::frame)) Unit }
}
