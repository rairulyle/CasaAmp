package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.playback.NORMAL_SPEED
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.userRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

class PathFixes(
    private val client: MaClient,
    session: MaSession,
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    scope: CoroutineScope,
) {
    private val _scopes = MutableStateFlow<Set<String>?>(null)

    /** What the signed-in account may do on the server, or null while that is not known. */
    val scopes: StateFlow<Set<String>?> = _scopes.asStateFlow()

    init {
        scope.launch {
            session.state.collectLatest { state ->
                _scopes.value = null
                if (state is SessionState.Ready) _scopes.value = grantedScopes()
            }
        }
    }

    suspend fun apply(fix: PathFix.Server) = when (fix.setting) {
        ServerSetting.NORMALISATION -> queues.setNormalisation(fix.playerId, on = false)
        ServerSetting.DSP -> players.turnOffDsp(fix.playerId)
        ServerSetting.CROSSFADE -> queues.setCrossfade(fix.playerId, on = false)
        ServerSetting.SPEED -> queues.setSpeed(fix.playerId, NORMAL_SPEED)
        ServerSetting.AMBIENT_SOUND -> queues.turnOffAmbientSound(fix.playerId)
    }

    /* From 2.11 a role can be one an admin made up, so only the server's own table says what it grants. */
    private suspend fun grantedScopes(): Set<String>? = try {
        val role = client.userRole()
        (client.call("auth/scopes") as? JsonObject)?.get(role)?.let { granted ->
            (granted as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }?.toSet()
        }
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
