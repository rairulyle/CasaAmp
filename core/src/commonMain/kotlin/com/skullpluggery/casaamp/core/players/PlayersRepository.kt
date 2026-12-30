package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.api.INVALID_DATA
import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.followSnapshot
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.levelsAfterStep
import com.skullpluggery.casaamp.core.playback.takesVolume
import com.skullpluggery.casaamp.core.playback.volumeMembersOf
import com.skullpluggery.casaamp.core.queues.playbackStartTimeout
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val volumeMaskHold = 2.seconds

/* The server steps by a size of its own if one is set there, so a step's level is a guess: not to stand for long. */
private val steppedMaskHold = 1.seconds

/* The last level requested for a player, shown over what the server reports until the server reports
   that level or a while has passed since the last reply: a speaker can report the level of an
   earlier press from a device callback that lands after the reply to a later one. */
private data class VolumeMask(
    val level: Int,
    val serverLevel: Int?,
    val inFlight: Int,
    val request: Int,
    val failed: Boolean = false,
)

class PlayersRepository(private val client: MaClient, session: MaSession, private val scope: CoroutineScope) {
    private val _players = MutableStateFlow<List<Player>>(emptyList())
    val players: StateFlow<List<Player>> = _players.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /* Guards every write to `_players` together with `masks`, so a mask and the level it hides never disagree. */
    private val lock = Mutex()
    private val masks = mutableMapOf<String, VolumeMask>()
    private var requests = 0
    private val reloads = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> follow()
                    is SessionState.SignedOut -> lock.withLock {
                        masks.clear()
                        _players.value = emptyList()
                        _loaded.value = false
                    }
                    is SessionState.Connecting -> Unit
                }
            }
        }
    }

    suspend fun setVolume(playerId: String, level: Int) {
        val target = level.coerceIn(0, 100)
        showing({ mapOf(playerId to target) }, volumeMaskHold) {
            client.call("players/cmd/volume_set", playerArgs(playerId) { put("volume_level", target) })
        }
    }

    /* The server's own step, from the level it last sent to the speaker: what that reports can be older. */
    suspend fun stepVolume(playerId: String, up: Boolean) =
        showing({ all -> levelsAfterStep(all.filter { it.playerId == playerId && takesVolume(it) }, up) }, steppedMaskHold) {
            client.call("players/cmd/volume_${if (up) "up" else "down"}", playerArgs(playerId))
        }

    /* It moves all the members, keeping the balance between them. */
    suspend fun stepGroupVolume(leaderId: String, up: Boolean) = showing(
        levels = { all -> all.firstOrNull { it.playerId == leaderId }?.let { levelsAfterStep(volumeMembersOf(it, all), up) }.orEmpty() },
        hold = steppedMaskHold,
    ) {
        client.call("players/cmd/group_volume_${if (up) "up" else "down"}", playerArgs(leaderId))
    }

    /* Shows the levels a command asks for at once, until the server has told of its own. */
    private suspend fun showing(levels: (List<Player>) -> Map<String, Int>, hold: Duration, command: suspend () -> Unit) {
        val asked = lock.withLock {
            levels(_players.value).mapValues { (playerId, level) ->
                val previous = masks[playerId]
                val shown = _players.value.firstOrNull { it.playerId == playerId }?.volumeLevel
                val mask = VolumeMask(level, previous?.serverLevel ?: shown, (previous?.inFlight ?: 0) + 1, ++requests)
                masks[playerId] = mask
                showLevel(playerId, level)
                mask.request
            }
        }
        var failed = true
        try {
            command()
            failed = false
        } finally {
            withContext(NonCancellable) { asked.forEach { (playerId, request) -> settle(playerId, request, failed, hold) } }
        }
    }

    suspend fun setMuted(playerId: String, muted: Boolean) {
        client.call("players/cmd/volume_mute", playerArgs(playerId) { put("muted", muted) })
    }

    suspend fun setGroupMuted(leaderId: String, muted: Boolean) {
        client.call("players/cmd/group_volume_mute", playerArgs(leaderId) { put("muted", muted) })
    }

    suspend fun setMembers(targetId: String, add: List<String> = emptyList(), remove: List<String> = emptyList()) {
        client.call(
            "players/cmd/set_members",
            buildJsonObject {
                put("target_player", targetId)
                putJsonArray("player_ids_to_add") { add.forEach(::add) }
                putJsonArray("player_ids_to_remove") { remove.forEach(::add) }
            },
        )
    }

    /* The server does not register a disabled player at all, so only its settings say that it is one. */
    suspend fun isDisabled(playerId: String): Boolean = try {
        config(playerId)["enabled"]?.jsonPrimitive?.booleanOrNull == false
    } catch (_: MaException) {
        false
    } catch (_: NotConnectedException) {
        false
    }

    /* What the server keeps of a player: its `name`, and an entry with its options for each of its `values`. */
    internal suspend fun config(playerId: String): JsonObject = configOf(client.call("config/players/get", playerArgs(playerId)))

    /* Only what is in `values` changes. Answers the config as it is then. */
    internal suspend fun saveConfig(playerId: String, values: Map<String, String>): JsonObject = configOf(
        client.call("config/players/save", playerArgs(playerId) { put("values", JsonObject(values.mapValues { JsonPrimitive(it.value) })) }),
    )

    private fun configOf(reply: JsonElement?): JsonObject = reply as? JsonObject ?: throw MaException(INVALID_DATA, details = null)

    /* The server replaces the whole DSP setup, so it gets its own back with only the switch changed. */
    suspend fun turnOffDsp(playerId: String) {
        val config = client.call("config/players/dsp/get", playerArgs(playerId)) as? JsonObject ?: throw MaException(INVALID_DATA, details = null)
        client.call(
            "config/players/dsp/save",
            playerArgs(playerId) { put("config", JsonObject(config + ("enabled" to JsonPrimitive(false)))) },
        )
    }

    suspend fun refresh() {
        reloads.send(Unit)
    }

    /* From 2.11 a player also stops at the end of what it plays; before that `mode` is ignored and `seconds` required. */
    suspend fun setSleepTimer(playerId: String, timer: SleepTimer) {
        when (timer) {
            SleepTimer.Off -> client.call("players/sleep_timer/clear", playerArgs(playerId))
            is SleepTimer.Minutes -> client.call("players/sleep_timer/set", playerArgs(playerId) { put("seconds", timer.count * 60) })
            SleepTimer.EndOfTrack -> client.call("players/sleep_timer/set", playerArgs(playerId) { put("mode", "end_of_item") })
        }
    }

    suspend fun playPause(playerId: String) {
        client.call("players/cmd/play_pause", playerArgs(playerId), timeout = playbackStartTimeout)
    }

    suspend fun pause(playerId: String) {
        client.call("players/cmd/pause", playerArgs(playerId))
    }

    /* The server keeps the queue and the place in it, frees the player, and stops the leader where one plays along. */
    suspend fun stop(playerId: String) {
        client.call("players/cmd/stop", playerArgs(playerId))
    }

    /* The server resumes the queue of a player that is not paused. */
    suspend fun play(playerId: String) {
        client.call("players/cmd/play", playerArgs(playerId), timeout = playbackStartTimeout)
    }

    private suspend fun follow() = client.followSnapshot(
        "players/all",
        onSnapshot = { reply ->
            lock.withLock { _players.value = decodeList<Player>(reply).map(::masked) }
            _loaded.value = true
        },
        onEvent = ::apply,
        reloads = reloads,
    )

    private suspend fun apply(event: Incoming.Event): Boolean {
        when (event.event) {
            "player_added", "player_updated" -> {
                val player = decodePlayer(event.data) ?: return false
                lock.withLock { upsert(masked(player)) }
            }
            "player_removed" -> event.objectId?.let { id ->
                lock.withLock { _players.update { list -> list.filterNot { it.playerId == id } } }
            }
        }
        return true
    }

    private fun decodePlayer(data: JsonElement?): Player? =
        runCatching { maJson.decodeFromJsonElement(Player.serializer(), data as JsonObject) }.getOrNull()

    private fun masked(player: Player): Player {
        val mask = masks[player.playerId] ?: return player
        if (player.volumeLevel == mask.level) {
            masks.remove(player.playerId)
            return player
        }
        masks[player.playerId] = mask.copy(serverLevel = player.volumeLevel)
        return player.copy(volumeLevel = mask.level)
    }

    private suspend fun settle(playerId: String, request: Int, failed: Boolean, hold: Duration) = lock.withLock {
        val mask = masks[playerId] ?: return@withLock
        val settled = mask.copy(inFlight = mask.inFlight - 1, failed = mask.failed || (failed && request == mask.request))
        when {
            settled.inFlight > 0 -> masks[playerId] = settled
            settled.failed -> unmask(playerId, settled)
            else -> {
                masks[playerId] = settled
                scope.launch {
                    delay(hold)
                    lock.withLock { masks[playerId]?.takeIf { it.request == settled.request }?.let { unmask(playerId, it) } }
                }
            }
        }
    }

    private fun unmask(playerId: String, mask: VolumeMask) {
        masks.remove(playerId)
        showLevel(playerId, mask.serverLevel)
    }

    private fun showLevel(playerId: String, level: Int?) =
        _players.update { list -> list.map { if (it.playerId == playerId) it.copy(volumeLevel = level) else it } }

    private fun upsert(player: Player) = _players.update { list ->
        if (list.any { it.playerId == player.playerId }) {
            list.map { if (it.playerId == player.playerId) player else it }
        } else {
            list + player
        }
    }

    private fun playerArgs(playerId: String, extra: JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject {
            put("player_id", playerId)
            extra()
        }
}
