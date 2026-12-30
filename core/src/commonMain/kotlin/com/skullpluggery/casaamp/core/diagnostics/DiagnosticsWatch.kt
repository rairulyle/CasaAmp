package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ClientEvents
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.playback.sourceOf
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** `drops` counts since the app started. */
data class ConnectionHistory(
    val connectedAt: Long? = null,
    val connections: Int = 0,
    val drops: Int = 0,
    val lastFailure: ConnectionFailure? = null,
    val lastFailureAt: Long? = null,
)

/* Reads come by the dozen on every page: only one that was slow or failed tells anything. */
private val slow = 1.seconds
private val reads = listOf("music/", "metadata/", "statistics/", "config/", "providers", "time", "auth/me", "auth/scopes", "auth/providers", "auth/signin_methods", "players/all", "player_queues/all", "player_queues/items", "player_queues/get")

internal fun isTelling(command: String, outcome: CallOutcome, took: Duration): Boolean =
    outcome != CallOutcome.GivenUp && (outcome != CallOutcome.Answered || took >= slow || reads.none(command::startsWith))

internal fun textOf(outcome: CallOutcome): String = when (outcome) {
    CallOutcome.Answered -> "answered"
    is CallOutcome.Refused -> "refused with error ${outcome.errorCode}"
    CallOutcome.NoReply -> "no reply"
    CallOutcome.NoConnection -> "no connection"
    CallOutcome.GivenUp -> "given up"
}

internal fun textOf(failure: ConnectionFailure): String =
    listOfNotNull(failure.trouble.name, failure.httpStatus?.let { "HTTP $it" }, failure.error).joinToString(", ")

/** Writes into the log what the app does with its server and its speakers, and remembers of it what a report tells. */
class DiagnosticsWatch(private val ring: LogRing, private val aliases: Aliases, private val now: () -> Long) : ClientEvents {
    private val history = MutableStateFlow(ConnectionHistory())
    private val timer = MutableStateFlow(StartTimer())

    val connection: ConnectionHistory get() = history.value
    val lastStart: MusicStart? get() = timer.value.last

    override fun calling(command: String) = timer.update { it.asked(command, now()) }

    override fun called(command: String, outcome: CallOutcome, took: Duration) {
        timer.update { it.answered(command, outcome, took) }
        if (isTelling(command, outcome, took)) ring.add("Command", "$command ${textOf(outcome)} after ${took.inWholeMilliseconds} ms")
    }

    override fun failed(failure: ConnectionFailure, errand: Boolean) {
        ring.add("Connection", if (errand) "a second connection failed, ${textOf(failure)}" else "failed, ${textOf(failure)}")
        if (errand) return
        history.update { it.copy(connectedAt = null, drops = it.drops + if (it.connectedAt != null) 1 else 0, lastFailure = failure, lastFailureAt = now()) }
    }

    fun follow(
        scope: CoroutineScope,
        connection: Flow<ConnectionState>,
        session: Flow<SessionState>,
        selected: Flow<Player?>,
        players: Flow<List<Player>>,
        queues: Flow<Map<String, PlayerQueue>>,
    ) {
        connection.onEach(::connectionIs).launchIn(scope)
        session.map(::lineOf).distinctUntilChanged().onEach { ring.add("Session", it) }.launchIn(scope)
        combine(selected, players, queues) { player, all, queueMap -> player?.let { sourceOf(it, all, queueMap) } }
            .map { source ->
                val title = source?.title?.ifEmpty { null }
                val heard = source?.isPlaying == true && !source.isStarting
                val before = timer.value.last?.heardAfter
                timer.update { it.playing(title, heard, now()) }
                timer.value.last?.heardAfter?.takeIf { it != before }?.let { ring.add("Playing", "heard ${it.inWholeMilliseconds} ms after it was asked for") }
                if (source == null) "no speaker selected" else lineOf(source.player, source.state.name.lowercase(), source.isStarting, title, source.activeQueue?.itemCount)
            }.distinctUntilChanged().onEach { ring.add("Playing", it) }.launchIn(scope)
        players.map { all -> all.map { it.playerId to it.available } }.distinctUntilChanged().map { all -> all.count { it.second } to all.size }
            .distinctUntilChanged().onEach { (available, all) -> ring.add("Speakers", "$available of $all available") }.launchIn(scope)
    }

    private fun connectionIs(state: ConnectionState) {
        when (state) {
            is ConnectionState.Connected -> {
                history.update { it.copy(connectedAt = now(), connections = it.connections + 1) }
                ring.add("Connection", "connected, server ${state.server.serverVersion}, schema ${state.server.schemaVersion}")
            }
            is ConnectionState.Connecting -> ring.add("Connection", "connecting, attempt ${state.attempt + 1}")
            ConnectionState.Disconnected -> {
                history.update { it.copy(connectedAt = null) }
                ring.add("Connection", "disconnected")
            }
        }
    }

    private fun lineOf(state: SessionState): String = when (state) {
        is SessionState.Ready -> "signed in"
        is SessionState.Connecting -> "waiting for the connection"
        is SessionState.SignedOut -> "signed out"
    }

    private fun lineOf(player: Player, state: String, starting: Boolean, title: String?, items: Int?): String = listOfNotNull(
        aliases.speaker(player.playerId),
        state,
        "starting".takeIf { starting },
        "unavailable".takeIf { !player.available },
        title?.let(aliases::item),
        items?.let { "$it in the queue" },
    ).joinToString(", ")
}
