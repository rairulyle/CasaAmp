package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The last time music was asked for here: when, how the server answered, and how long until it was heard. */
data class MusicStart(
    val command: String,
    val atMillis: Long,
    val outcome: CallOutcome? = null,
    val answeredAfter: Duration? = null,
    val heardAfter: Duration? = null,
)

private const val PLAY_PAUSE = "play_pause"

private val startCommands = setOf("play", PLAY_PAUSE, "play_media", "play_index", "resume", "next", "previous", "skip", "seek", "transfer")

private fun startsMusic(command: String) = command.substringAfterLast('/') in startCommands &&
    (command.startsWith("players/cmd/") || command.startsWith("player_queues/"))

/* What sounds when music is asked for goes on for a moment: only a silence or another item after the press ends the wait. */
internal data class StartTimer(val last: MusicStart? = null, private val item: String? = null, private val heard: Boolean = false, private val changed: Boolean = false) {
    fun asked(command: String, now: Long): StartTimer = when {
        !startsMusic(command) -> this
        command.endsWith(PLAY_PAUSE) && heard -> this
        else -> copy(last = MusicStart(command, now), changed = !heard)
    }

    fun answered(command: String, outcome: CallOutcome, took: Duration): StartTimer =
        if (last?.command == command && last.outcome == null) copy(last = last.copy(outcome = outcome, answeredAfter = took)) else this

    fun playing(item: String?, heard: Boolean, now: Long): StartTimer {
        val changed = changed || !heard || item != this.item
        val waits = last != null && last.heardAfter == null
        val ends = waits && changed && heard
        return copy(last = if (ends) last?.copy(heardAfter = (now - last.atMillis).milliseconds) else last, item = item, heard = heard, changed = changed && !ends)
    }
}
