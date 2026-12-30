package com.skullpluggery.casaamp.core.providers

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.reconnectDelay
import com.skullpluggery.casaamp.core.library.SourceOption
import com.skullpluggery.casaamp.core.library.librarySource
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.ProviderMapping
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
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

@Serializable
private data class ProviderInstance(
    @SerialName("instance_id") val instanceId: String,
    val type: String = "",
    val domain: String = "",
    val name: String = "",
    val available: Boolean = true,
    @SerialName("is_streaming_provider") val isStreamingProvider: Boolean? = null,
    @SerialName("supported_features") val supportedFeatures: List<String> = emptyList(),
)

@Serializable
private data class ProviderManifest(
    val domain: String,
    @SerialName("icon_images") val iconImages: List<String> = emptyList(),
)

/* A provider that can make a playlist of tracks and add to it later. */
data class PlaylistMaker(val instanceId: String, val name: String, internal val takesAny: Boolean = true)

/* A domain names a provider only while one instance of it is loaded; two Tidal accounts have two names. */
data class ProviderNames(
    private val byInstance: Map<String, String>,
    private val byDomain: Map<String, String>,
    private val nonStreaming: Set<String> = emptySet(),
    private val artistAlbums: Set<String>? = null,
    private val domains: Map<String, String> = emptyMap(),
    private val iconVariants: Map<String, Set<ProviderIconVariant>> = emptyMap(),
    private val serverId: String = "",
    private val music: Set<String> = emptySet(),
    private val searchable: Set<String> = emptySet(),
    private val playable: Set<String>? = null,
    private val withoutFolders: Set<String> = emptySet(),
    private val playlistMakers: List<PlaylistMaker> = emptyList(),
) {
    fun nameOf(instanceOrDomain: String): String? = byInstance[instanceOrDomain] ?: byDomain[instanceOrDomain]

    fun sourceOf(instanceOrDomain: String): ProviderSource? {
        val name = nameOf(instanceOrDomain) ?: return null
        val domain = domains[instanceOrDomain] ?: instanceOrDomain
        return ProviderSource(name, preferredIcon(serverId, domain, iconVariants[domain].orEmpty()))
    }

    /* The provider a folder where browsing starts stands for; from 2.11 one can stand for all of a domain. Null for any other folder. */
    fun browsedSource(folder: MediaItem): ProviderSource? {
        if (folder.itemId != PROVIDER_FOLDER) return null
        val instance = folder.path.orEmpty().substringBefore("://")
        return sourceOf(instance) ?: domains.entries.firstOrNull { it.value == folder.provider }?.let { sourceOf(it.key) }
    }

    internal fun canBrowse(instanceId: String): Boolean = instanceId != LIVE_INPUTS && instanceId !in withoutFolders

    /* The accounts of one streaming service are one source, named as the first of them. */
    fun sourcesOf(instances: Collection<String>): List<SourceOption> = instances
        .groupBy { if (isNonStreaming(it)) it else domains[it] ?: it }
        .mapNotNull { (key, accounts) -> sourceOf(accounts.min())?.let { SourceOption(key, it, accounts) } }
        .sortedBy { it.provider?.name?.lowercase() }

    /** What kind of provider an instance is, whatever its owner calls it: `sonos` for `sonos--x7Kq2`. */
    internal fun kindOf(instance: String): String = domains[instance] ?: instance.substringBefore(INSTANCE_MARK)

    /** The kinds of the music providers, and how many there are of each. */
    internal val musicKinds: Map<String, Int> get() = music.groupingBy(::kindOf).eachCount()

    fun musicSources(): List<SourceOption> = sourcesOf(music)

    fun searchSources(): List<SourceOption> = listOf(librarySource) + sourcesOf(searchable)

    internal fun instanceOf(domain: String): String? = domains.entries.firstOrNull { it.value == domain }?.key

    internal fun isNonStreaming(instanceId: String): Boolean = instanceId in nonStreaming

    /* Where a new playlist can hold the track, Music Assistant's own first. A service without a stream of its own takes only
       tracks that it has. */
    fun playlistMakersFor(track: MediaItem): List<PlaylistMaker> =
        playlistMakers.filter { maker -> maker.takesAny || track.providerMappings.any { it.providerInstance == maker.instanceId } }

    /* The server skips a source that is not available now, and lets another account of a streaming service stand in. */
    internal fun canPlay(mapping: ProviderMapping): Boolean =
        playable == null || mapping.providerInstance in playable || mapping.providerDomain in playable

    /* Before the list is read, every provider may be asked; the server answers an empty list for one that cannot. */
    fun listsArtistAlbums(instanceId: String): Boolean = artistAlbums?.contains(instanceId) ?: true

    companion object {
        val NONE = ProviderNames(emptyMap(), emptyMap())
    }
}

private const val MUSIC = "music"
private const val INSTANCE_MARK = "--"
private const val ARTIST_ALBUMS = "artist_albums"
private const val SEARCH = "search"
private const val BROWSE = "browse"
private const val BUILT_IN = "builtin"
private const val EDITS_PLAYLISTS = "playlist_tracks_edit"
private val makesPlaylists = setOf("playlist_create", "playlist_create_tracks")
private const val PROVIDER_FOLDER = "root"
private const val LIVE_INPUTS = "live_sources"

/* nonStreaming is the server's own "non_streaming_providers" (mass.py), which ranks their mappings one point higher. */
private fun namesOf(providers: List<ProviderInstance>, manifests: List<ProviderManifest>, serverId: String): ProviderNames {
    val named = providers.filter { it.name.isNotBlank() }
    return ProviderNames(
        byInstance = named.associate { it.instanceId to it.name },
        byDomain = named.groupBy { it.domain }.filterValues { it.size == 1 }.mapValues { (_, only) -> only.single().name },
        nonStreaming = providers.filterNot { it.type == MUSIC && it.isStreamingProvider == true }.map { it.instanceId }.toSet(),
        artistAlbums = providers.filter { ARTIST_ALBUMS in it.supportedFeatures }.map { it.instanceId }.toSet(),
        domains = providers.filter { it.domain.isNotBlank() }.associate { it.instanceId to it.domain },
        iconVariants = manifests.associate { manifest -> manifest.domain to manifest.iconImages.mapNotNull(ProviderIconVariant::fromWire).toSet() },
        serverId = serverId,
        music = providers.filter { it.type == MUSIC }.map { it.instanceId }.toSet(),
        searchable = providers.filter { it.type == MUSIC && SEARCH in it.supportedFeatures }.map { it.instanceId }.toSet(),
        playable = providers.filter { it.available }.flatMap { listOfNotNull(it.instanceId, it.domain.takeIf { _ -> it.isStreamingProvider == true }) }.toSet(),
        withoutFolders = providers.filter { BROWSE !in it.supportedFeatures }.map { it.instanceId }.toSet(),
        playlistMakers = named
            .filter { it.available && EDITS_PLAYLISTS in it.supportedFeatures && it.supportedFeatures.any(makesPlaylists::contains) }
            .sortedWith(compareBy({ it.domain != BUILT_IN }, { it.name.lowercase() }))
            .map { PlaylistMaker(it.instanceId, it.name, takesAny = it.domain == BUILT_IN || it.isStreamingProvider == true) },
    )
}

private sealed interface Wanted {
    data class Load(val seq: Int, val serverId: String) : Wanted
    data object Forget : Wanted
}

class ProvidersRepository(
    private val client: MaClient,
    private val session: MaSession,
    scope: CoroutineScope,
    private val decoding: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _names = MutableStateFlow(ProviderNames.NONE)
    val names: StateFlow<ProviderNames> = _names.asStateFlow()

    private val iconsLock = Mutex()
    private val icons = mutableMapOf<ProviderIconRef, ProviderIconImage?>()

    init {
        scope.launch {
            session.state
                .mapNotNull { state ->
                    when (state) {
                        is SessionState.Ready -> Wanted.Load(state.seq, state.server.serverId)
                        is SessionState.SignedOut -> Wanted.Forget
                        is SessionState.Connecting -> null
                    }
                }
                .distinctUntilChanged()
                .collectLatest { wanted ->
                    iconsLock.withLock { icons.clear() }
                    when (wanted) {
                        is Wanted.Load -> merge(flowOf(Unit), client.events.filter { it.event == "providers_updated" }.map {}).collectLatest { load(wanted.serverId) }
                        Wanted.Forget -> _names.value = ProviderNames.NONE
                    }
                }
        }
    }

    /* Tried again until it succeeds: the names are read seldom, so one failure would leave them off. */
    private suspend fun load(serverId: String) {
        var attempt = 0
        while (true) {
            try {
                val reply = client.call("providers")
                val manifests = try {
                    client.call("providers/manifests")
                } catch (_: MaException) {
                    null
                }
                _names.value = withContext(decoding) { namesOf(decodeList(reply), decodeList(manifests), serverId) }
                return
            } catch (_: MaException) {
            } catch (_: NotConnectedException) {
            }
            delay(reconnectDelay(attempt++))
        }
    }

    /* An image the server has no file for is remembered as none; a failed call is asked again next time. One call
       at a time, so the several requests a list makes for one icon at once ask the server once. A ref named for
       another server (the list read before an address change) is never asked of this one. */
    suspend fun icon(ref: ProviderIconRef): ProviderIconImage? = iconsLock.withLock {
        if ((session.state.value as? SessionState.Ready)?.server?.serverId != ref.serverId) return null
        if (ref in icons) return icons[ref]
        val reply = try {
            client.call(
                "providers/icon",
                buildJsonObject {
                    put("provider", ref.domain)
                    put("variant", ref.variant.wire)
                },
            )
        } catch (_: MaException) {
            return null
        } catch (_: NotConnectedException) {
            return null
        }
        val image = (reply as? JsonPrimitive)?.contentOrNull?.let { withContext(decoding) { parseIconDataUri(it) } }
        icons[ref] = image
        image
    }
}
