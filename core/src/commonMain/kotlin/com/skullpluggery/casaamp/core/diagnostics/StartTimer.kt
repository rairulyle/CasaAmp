package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The last time music was asked for here: what, when, and how long until the server answered, until it named another item than
 * before, and until that was heard. All are counted from the asking. `items` and `source` are of the queue once it was named.
 * `positionTold` is false where the server only said that it plays, for so long that it was taken as heard.
 */
data class MusicStart(
    val command: String,
    val atMillis: Long,
    val thing: String? = null,
    val outcome: CallOutcome? = null,
    val answeredAfter: Duration? = null,
    val namedAfter: Duration? = null,
    val heardAfter: Duration? = null,
    val items: Int? = null,
    val source: String? = null,
    val positionTold: Boolean = true,
)

/** What plays, as far as a start is concerned. `item` is the queue's own id of it. */
internal data class PlayingItem(val item: String? = null, val heard: Boolean = false, val items: Int? = null, val source: String? = null, val positionTold: Boolean = true)

private const val PLAY_PAUSE = "play_pause"

private val startCommands = setOf("play", PLAY_PAUSE, "play_media", "play_index", "resume", "next", "previous", "skip", "seek", "transfer")

internal fun startsMusic(command: String) = command.substringAfterLast('/') in startCommands &&
    (command.startsWith("players/cmd/") || command.startsWith("player_queues/"))

/* What sounds when music is asked for goes on for a moment: only a silence or another item after the press ends the wait. */
internal data class StartTimer(val last: MusicStart? = null, private val now: PlayingItem = PlayingItem(), private val changed: Boolean = false) {
    fun asked(command: String, thing: String?, at: Long): StartTimer = when {
        !startsMusic(command) -> this
        command.endsWith(PLAY_PAUSE) && now.heard -> this
        else -> copy(last = MusicStart(command, at, thing), changed = !now.heard)
    }

    fun answered(command: String, outcome: CallOutcome, took: Duration): StartTimer =
        if (last?.command == command && last.outcome == null) copy(last = last.copy(outcome = outcome, answeredAfter = took)) else this

    fun playing(next: PlayingItem, at: Long): StartTimer {
        val another = next.item != null && next.item != now.item
        val moved = changed || !next.heard || next.item != now.item
        val start = last?.takeIf { it.heardAfter == null } ?: return copy(now = next, changed = moved)
        val since = (at - start.atMillis).milliseconds
        val named = start.namedAfter ?: since.takeIf { another }
        val heard = since.takeIf { moved && next.heard }
        val told = named != null || heard != null
        return copy(
            last = start.copy(namedAfter = named, heardAfter = heard, items = next.items.takeIf { told }, source = next.source.takeIf { told }, positionTold = next.positionTold),
            now = next,
            changed = moved && heard == null,
        )
    }
}
