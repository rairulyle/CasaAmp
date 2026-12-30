package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.UNKNOWN_ERROR
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.playback.speakerNameOf
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.CONFIGURE_PLAYERS
import com.skullpluggery.casaamp.core.session.CONFIGURE_SERVER
import com.skullpluggery.casaamp.core.session.CONTROL_QUEUES
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.grants
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

private const val OUTPUT_CHANNELS = "output_channels"

/* A speaker reached in more than one way has the settings of each: those of a linked protocol under this prefix. */
private const val OF_PROTOCOL = "||protocol||"

/** Which part of the music a speaker plays; one on the left and one on the right make a stereo pair. */
enum class OutputChannels(internal val wire: String) { STEREO("stereo"), LEFT("left"), RIGHT("right") }

/** `current` is null when it is none of the choices, or not the same for every way the speaker is reached. */
data class ChannelSetting(val current: OutputChannels?)

/** Which speakers' settings this account may change: `all` of them, or only the crossfade of those that have one. The server asks
 *  less of an account for a queue's crossfade than for the settings of a speaker. */
data class SettingsOffer(val all: Boolean, private val crossfading: Set<String> = emptySet()) {
    fun isFor(playerId: String): Boolean = all || playerId in crossfading
}

class SpeakerSettings(
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val scopes: StateFlow<Set<String>?>,
    private val session: MaSession,
    scope: CoroutineScope,
) {
    private val refusedAccount = MutableStateFlow<String?>(null)

    /** False once the server has refused this account a change, also where it did not say beforehand what the account may do. */
    val offered: StateFlow<Boolean> = combine(scopes, refusedAccount, session.accounts) { granted, refused, accounts ->
        grants(granted, CONFIGURE_PLAYERS) && (refused == null || accounts.none { it.active && it.id == refused })
    }.stateIn(scope, SharingStarted.Eagerly, grants(scopes.value, CONFIGURE_PLAYERS))

    /** Every screen shows the new name once the server tells of the changed player. False when nothing but spaces was typed. */
    suspend fun rename(playerId: String, input: String): Boolean {
        val name = speakerNameOf(input) ?: return false
        save(playerId, mapOf("name" to name))
        return true
    }

    /** For a speaker that has taken `input` as its own name: one Music Assistant holds for it would still win, so it follows.
     *  Without one, or for an account that may not change it, nothing is saved. */
    suspend fun replaceHeldName(playerId: String, input: String) {
        if (offered.value && heldName(playerId) != null) rename(playerId, input)
    }

    /** Whether Music Assistant holds a name for the speaker that this account may not change. `shownName` says when to look again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun nameFixed(playerId: Flow<String?>, shownName: Flow<String?>): Flow<Boolean> =
        combine(playerId, shownName, offered, session.state.map { it is SessionState.Ready }.distinctUntilChanged()) { id, _, mayChange, ready ->
            id.takeIf { ready && !mayChange }
        }.mapLatest { id -> id != null && attempt { heldName(id) } != null }
            .distinctUntilChanged()

    /* The server has no settings of a speaker that it knows only while it is connected. */
    private suspend fun heldName(playerId: String): String? = try {
        players.config(playerId).text("name")?.ifBlank { null }
    } catch (e: MaException) {
        if (e.errorCode == UNKNOWN_ERROR) null else throw e
    }

    /** Null when the server offers no such choice for this speaker. */
    suspend fun outputChannels(playerId: String): ChannelSetting? = channelSettingOf(players.config(playerId))

    suspend fun setOutputChannels(playerId: String, channels: OutputChannels): ChannelSetting? {
        val keys = channelEntriesOf(players.config(playerId)).keys
        return if (keys.isEmpty()) null else channelSettingOf(save(playerId, keys.associateWith { channels.wire }))
    }

    /** Whether the tracks of each speaker's queue run into one another. */
    val crossfades: Flow<Map<String, Boolean>> = queues.queues
        .map { all -> all.mapNotNull { (id, queue) -> queue.crossfadeEnabled?.let { id to it } }.toMap() }
        .distinctUntilChanged()

    val offer: Flow<SettingsOffer> = combine(offered, scopes, crossfades) { all, granted, crossfades ->
        SettingsOffer(all, if (grants(granted, CONTROL_QUEUES)) crossfades.keys else emptySet())
    }.distinctUntilChanged()

    /** Null when the server does not tell. */
    suspend fun sound(playerId: String): SoundSettings? = attempt { queues.config(playerId) }?.let {
        soundSettingsOf(it, attempt { queues.defaults() }, mayChangeLength = grants(scopes.value, CONFIGURE_SERVER))
    }

    suspend fun setNormalization(playerId: String, on: Boolean): SoundSettings? {
        noted { queues.setNormalisation(playerId, on) }
        return sound(playerId)
    }

    suspend fun setCrossfade(playerId: String, on: Boolean) = queues.setCrossfade(playerId, on)

    suspend fun setCrossfadeSeconds(seconds: Int) = queues.setCrossfadeSeconds(seconds)

    private suspend fun save(playerId: String, values: Map<String, String>): JsonObject = noted { players.saveConfig(playerId, values) }

    private suspend fun <T> noted(change: suspend () -> T): T {
        val account = session.accountId
        return try {
            change()
        } catch (e: MaException) {
            if (e.isPermissionDenied) refusedAccount.value = account
            throw e
        }
    }
}

private fun channelSettingOf(config: JsonObject): ChannelSetting? {
    val entries = channelEntriesOf(config).values.ifEmpty { return null }
    val value = entries.map { it.text("value") ?: it.text("default_value") }.distinct().singleOrNull()
    return ChannelSetting(OutputChannels.entries.firstOrNull { it.wire == value })
}

private fun channelEntriesOf(config: JsonObject): Map<String, JsonObject> =
    (config["values"] as? JsonObject).orEmpty()
        .filterKeys { it.substringAfter(OF_PROTOCOL) == OUTPUT_CHANNELS }
        .mapNotNull { (key, entry) -> (entry as? JsonObject)?.takeIf(::offersChannels)?.let { key to it } }
        .toMap()

private fun offersChannels(entry: JsonObject): Boolean {
    val offered = (entry["options"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().filterNot { it.flag("disabled") }.map { it.text("value") }
    return !entry.flag("hidden") && !entry.flag("read_only") && OutputChannels.entries.all { it.wire in offered }
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true
