package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/* Levels requested by volume_set commands still in flight, in send order, and the last level the
   server reported meanwhile. Player events for earlier presses must not overwrite a newer request. */
private data class VolumeRequests(val targets: List<Int>, val serverLevel: Int?)

class PlayersRepository(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _players = MutableStateFlow<List<Player>>(emptyList())
    val players: StateFlow<List<Player>> = _players.asStateFlow()
    private val volumeRequests = MutableStateFlow<Map<String, VolumeRequests>>(emptyMap())

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> follow()
                    is SessionState.SignedOut -> _players.value = emptyList()
                    is SessionState.Connecting -> Unit
                }
            }
        }
    }

    suspend fun setVolume(playerId: String, level: Int) {
        val target = level.coerceIn(0, 100)
        val shown = players.value.firstOrNull { it.playerId == playerId }?.volumeLevel
        volumeRequests.update { all ->
            val requests = all[playerId] ?: VolumeRequests(emptyList(), shown)
            all + (playerId to requests.copy(targets = requests.targets + target))
        }
        updatePlayer(playerId) { it.copy(volumeLevel = target) }
        try {
            client.call("players/cmd/volume_set", playerArgs(playerId) { put("volume_level", target) })
        } catch (e: Exception) {
            settleVolume(playerId, target, failed = true)
            throw e
        }
        settleVolume(playerId, target, failed = false)
    }

    suspend fun setMuted(playerId: String, muted: Boolean) {
        client.call("players/cmd/volume_mute", playerArgs(playerId) { put("muted", muted) })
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

    suspend fun playPause(playerId: String) {
        client.call("players/cmd/play_pause", playerArgs(playerId))
    }

    /* Events are subscribed to before the snapshot is requested and applied after it, in order, so an
       event that lands while the snapshot is in flight is not overwritten by it. The session leaving
       Ready cancels this, which drops every event still buffered. */
    private suspend fun follow() = coroutineScope {
        val events = Channel<Incoming.Event>(Channel.UNLIMITED)
        launch(start = CoroutineStart.UNDISPATCHED) { client.events.collect(events::send) }
        load()?.let { snapshot -> _players.value = snapshot.map(::withRequestedVolume) }
        for (event in events) apply(event)
    }

    private suspend fun load(): List<Player>? = try {
        decodeList<Player>(client.call("players/all"))
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }

    private fun apply(event: Incoming.Event) {
        when (event.event) {
            "player_added", "player_updated" ->
                decodePlayer(event.data)?.let { upsert(withRequestedVolume(it)) }
            "player_removed" -> event.objectId?.let { id -> _players.update { list -> list.filterNot { it.playerId == id } } }
        }
    }

    private fun decodePlayer(data: JsonElement?): Player? =
        runCatching { maJson.decodeFromJsonElement(Player.serializer(), data as JsonObject) }.getOrNull()

    private fun withRequestedVolume(player: Player): Player {
        val requests = volumeRequests.updateAndGet { all ->
            val pending = all[player.playerId] ?: return@updateAndGet all
            all + (player.playerId to pending.copy(serverLevel = player.volumeLevel))
        }[player.playerId]
        val requested = requests?.targets?.lastOrNull() ?: return player
        return player.copy(volumeLevel = requested)
    }

    private fun settleVolume(playerId: String, target: Int, failed: Boolean) {
        var settled: VolumeRequests? = null
        volumeRequests.update { all ->
            val requests = all[playerId] ?: return@update all
            val remaining = requests.copy(targets = requests.targets - target)
            settled = remaining
            if (remaining.targets.isEmpty()) all - playerId else all + (playerId to remaining)
        }
        val remaining = settled ?: return
        when {
            remaining.targets.isNotEmpty() -> updatePlayer(playerId) { it.copy(volumeLevel = remaining.targets.last()) }
            failed -> updatePlayer(playerId) { it.copy(volumeLevel = remaining.serverLevel) }
        }
    }

    private fun upsert(player: Player) = _players.update { list ->
        if (list.any { it.playerId == player.playerId }) {
            list.map { if (it.playerId == player.playerId) player else it }
        } else {
            list + player
        }
    }

    private fun updatePlayer(playerId: String, change: (Player) -> Player) =
        _players.update { list -> list.map { if (it.playerId == playerId) change(it) else it } }

    private fun playerArgs(playerId: String, extra: JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject {
            put("player_id", playerId)
            extra()
        }
}
