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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

class PlayersRepository(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _players = MutableStateFlow<List<Player>>(emptyList())
    val players: StateFlow<List<Player>> = _players.asStateFlow()

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> refresh()
                    is SessionState.SignedOut -> _players.value = emptyList()
                    is SessionState.Connecting -> Unit
                }
            }
        }
        scope.launch { client.events.collect(::apply) }
    }

    suspend fun setVolume(playerId: String, level: Int) {
        val target = level.coerceIn(0, 100)
        val previous = players.value.firstOrNull { it.playerId == playerId }?.volumeLevel
        updatePlayer(playerId) { it.copy(volumeLevel = target) }
        try {
            client.call("players/cmd/volume_set", playerArgs(playerId) { put("volume_level", target) })
        } catch (e: Exception) {
            updatePlayer(playerId) { if (it.volumeLevel == target) it.copy(volumeLevel = previous) else it }
            throw e
        }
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

    private suspend fun refresh() {
        val reply = try {
            client.call("players/all")
        } catch (_: MaException) {
            return
        } catch (_: NotConnectedException) {
            return
        }
        _players.value = decodeList(reply)
    }

    private fun apply(event: Incoming.Event) {
        when (event.event) {
            "player_added", "player_updated" -> decodePlayer(event.data)?.let(::upsert)
            "player_removed" -> event.objectId?.let { id -> _players.update { list -> list.filterNot { it.playerId == id } } }
        }
    }

    private fun decodePlayer(data: JsonElement?): Player? =
        runCatching { maJson.decodeFromJsonElement(Player.serializer(), data as JsonObject) }.getOrNull()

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
