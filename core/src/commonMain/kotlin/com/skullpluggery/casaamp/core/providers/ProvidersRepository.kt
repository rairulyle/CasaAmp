package com.skullpluggery.casaamp.core.providers

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.reconnectDelay
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
private data class ProviderInstance(
    @SerialName("instance_id") val instanceId: String,
    val type: String = "",
    val domain: String = "",
    val name: String = "",
    @SerialName("is_streaming_provider") val isStreamingProvider: Boolean? = null,
    @SerialName("supported_features") val supportedFeatures: List<String> = emptyList(),
)

/* A domain names a provider only while one instance of it is loaded; two Tidal accounts have two names. */
data class ProviderNames(
    private val byInstance: Map<String, String>,
    private val byDomain: Map<String, String>,
    private val nonStreaming: Set<String> = emptySet(),
    private val artistAlbums: Set<String>? = null,
) {
    fun nameOf(instanceOrDomain: String): String? = byInstance[instanceOrDomain] ?: byDomain[instanceOrDomain]

    internal fun isNonStreaming(instanceId: String): Boolean = instanceId in nonStreaming

    /* Before the list is read, every provider may be asked; the server answers an empty list for one that cannot. */
    fun listsArtistAlbums(instanceId: String): Boolean = artistAlbums?.contains(instanceId) ?: true

    companion object {
        val NONE = ProviderNames(emptyMap(), emptyMap())
    }
}

private const val MUSIC = "music"
private const val ARTIST_ALBUMS = "artist_albums"

/* nonStreaming is the server's own "non_streaming_providers" (mass.py), which ranks their mappings one point higher. */
private fun namesOf(providers: List<ProviderInstance>): ProviderNames {
    val named = providers.filter { it.name.isNotBlank() }
    return ProviderNames(
        byInstance = named.associate { it.instanceId to it.name },
        byDomain = named.groupBy { it.domain }.filterValues { it.size == 1 }.mapValues { (_, only) -> only.single().name },
        nonStreaming = providers.filterNot { it.type == MUSIC && it.isStreamingProvider == true }.map { it.instanceId }.toSet(),
        artistAlbums = providers.filter { ARTIST_ALBUMS in it.supportedFeatures }.map { it.instanceId }.toSet(),
    )
}

private sealed interface Wanted {
    data class Load(val seq: Int) : Wanted
    data object Forget : Wanted
}

class ProvidersRepository(
    private val client: MaClient,
    session: MaSession,
    scope: CoroutineScope,
    private val decoding: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _names = MutableStateFlow(ProviderNames.NONE)
    val names: StateFlow<ProviderNames> = _names.asStateFlow()

    init {
        scope.launch {
            session.state
                .mapNotNull { state ->
                    when (state) {
                        is SessionState.Ready -> Wanted.Load(state.seq)
                        is SessionState.SignedOut -> Wanted.Forget
                        is SessionState.Connecting -> null
                    }
                }
                .distinctUntilChanged()
                .collectLatest { wanted ->
                    when (wanted) {
                        is Wanted.Load -> load()
                        Wanted.Forget -> _names.value = ProviderNames.NONE
                    }
                }
        }
    }

    /* Tried again until it succeeds: the names are read once per connection, so one failure would leave them off. */
    private suspend fun load() {
        var attempt = 0
        while (true) {
            try {
                val reply = client.call("providers")
                _names.value = withContext(decoding) { namesOf(decodeList(reply)) }
                return
            } catch (_: MaException) {
            } catch (_: NotConnectedException) {
            }
            delay(reconnectDelay(attempt++))
        }
    }
}
