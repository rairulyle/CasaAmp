package com.skullpluggery.casaamp.core.party

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.minutes

private const val PARTY = "party"

/* A link ends after some hours, and which speaker is the party's can follow the music; the server tells of neither. */
private val refreshEvery = 1.minutes

sealed interface PartyCode {
    data object Loading : PartyCode
    data object Failed : PartyCode

    /* Not a data class: as text it would give the server's address away. */
    class Ready(val url: String, val speakerName: String?) : PartyCode
}

@OptIn(ExperimentalCoroutinesApi::class)
class PartyRepository(
    private val client: MaClient,
    session: MaSession,
    names: StateFlow<ProviderNames>,
    private val players: StateFlow<List<Player>>,
    scope: CoroutineScope,
) {
    private val connection: Flow<Int?> = session.state.map { (it as? SessionState.Ready)?.seq }.distinctUntilChanged()

    /** Whether the server has the Party plugin with guest access on. Asking for the link would tell too, but starts its hours. */
    val offered: StateFlow<Boolean> = combine(session.state, names, events("providers_updated").onStart { emit(Unit) }) { state, loaded, _ -> state to loaded }
        .transformLatest { (state, loaded) ->
            when (state) {
                is SessionState.Ready -> guestAccess(loaded.instanceOf(PARTY))?.let { emit(it) }
                is SessionState.SignedOut -> emit(false)
                is SessionState.Connecting -> Unit
            }
        }.stateIn(scope, SharingStarted.Eagerly, false)

    /** The code for guests to scan, kept current for as long as it is collected. */
    val code: Flow<PartyCode> = connection
        .flatMapLatest { merge(ticks, events("providers_updated", "core_state_updated")) }
        .mapLatest { read() }
        .runningFold<PartyCode?, PartyCode>(PartyCode.Loading) { last, read -> read ?: last as? PartyCode.Ready ?: PartyCode.Failed }
        .distinctUntilChanged()

    private val ticks: Flow<Unit>
        get() = flow {
            while (true) {
                emit(Unit)
                delay(refreshEvery)
            }
        }

    private fun events(vararg wanted: String): Flow<Unit> = client.events.filter { it.event in wanted }.map {}

    /* Null while it cannot be known. */
    private suspend fun guestAccess(instanceId: String?): Boolean? {
        if (instanceId == null) return false
        return try {
            val value = client.call(
                "config/providers/get_value",
                buildJsonObject {
                    put("instance_id", instanceId)
                    put("key", "enable_guest_access")
                },
            )
            (value as? JsonPrimitive)?.booleanOrNull == true
        } catch (_: MaException) {
            false
        } catch (_: NotConnectedException) {
            null
        }
    }

    /* Null when the server gave no answer. The link is the server's own: it settles between its external address, remote
       access and its address at home. */
    private suspend fun read(): PartyCode? = attempt {
        val url = text("party/url") ?: return@attempt PartyCode.Failed
        val playerId = attempt { text("party/player") }
        PartyCode.Ready(url, players.value.firstOrNull { it.playerId == playerId }?.name?.ifBlank { null })
    }

    private suspend fun text(command: String): String? = (client.call(command) as? JsonPrimitive)?.contentOrNull
}
