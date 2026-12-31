package com.skullpluggery.casaamp.core.dev

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.options
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/* Tokens carry a fixed prefix instead of living in a table, so a token issued before a restart
   still authenticates afterwards, the way a real server's stored tokens do. A start with another
   token epoch rejects them, as a server whose stored tokens were lost would. */
private const val NAMING_SECONDS = 0.5
private const val TOKEN_PREFIX = "casaamp-dev-token-"

private val imageSizes = setOf(0, 80, 160, 256, 512, 1024)
private const val ORIGINAL_IMAGE_SIZE = 600
private val hexId = Regex("[0-9a-f]{64}")
private val libraryKinds = listOf("artists", "albums", "tracks", "playlists", "radios", "genres", "audiobooks", "podcasts")
private const val CHUNK_SIZE = 500
private val chunkedCommands = setOf("music/playlists/playlist_tracks", "music/podcasts/podcast_episodes")
private const val RELEASES_PAGE = 100
private const val LIBRARY_ROW_LIMIT = 10
private const val SLOW_MUSIC_MILLIS = 1_500L

private class Connection(val host: String) {
    val outgoing = Channel<String>(Channel.UNLIMITED)

    @Volatile var token: String? = null

    @Volatile var user: DevUser? = null
}

class DevServer(
    private val port: Int,
    bigQueue: Boolean = false,
    bigLibrary: Boolean = false,
    noSpoken: Boolean = false,
    private val eventDelayMillis: Long = 0,
    private val musicDelayMillis: Long = 0,
    private val flaky: Boolean = false,
    partyPlugin: Boolean = false,
    tidal: Boolean = false,
    tokenEpoch: String = "",
    private val serverId: String = DEV_SERVER_ID,
    private val serverVersion: String = DEV_SERVER_VERSION,
    bufferSeconds: Double = 0.0,
    passwords: Boolean = true,
    homeAssistant: Boolean = !passwords,
    approvalSeconds: Int = DEV_APPROVAL_SECONDS,
    private val beforePlayback: (suspend (String) -> Unit)? = null,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    private val is210 = serverVersion.startsWith("2.10")
    private val schema = if (is210) 65 else if (serverVersion.startsWith("2.11")) 133 else DEV_SCHEMA
    private val signIns = DevSignIn(schema, passwords, homeAssistant, approvalSeconds, now, ::session)
    private val tokenPrefix = TOKEN_PREFIX + tokenEpoch.let { if (it.isEmpty()) it else "$it-" }

    private val subscribers = ConcurrentHashMap.newKeySet<Connection>()
    private val revokedTokens = ConcurrentHashMap.newKeySet<String>()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    /* Commands run synchronously on the thread that answers them, so the events a command emits can be held per thread. */
    private val heldEvents = ThreadLocal<MutableList<JsonObject>?>()

    /* The real server tells of a changed speaker a moment after the change, once however often it changed, and so after
       the reply to the command that changed it. */
    private val changedPlayers = ThreadLocal<MutableSet<String>?>()

    val world = DevWorld(bigQueue, bigLibrary, noSpoken, tidal, is210 = is210, bufferSeconds = bufferSeconds, now = now) { event ->
        val changed = changedPlayers.get()?.takeIf { event.optionalText("event") == "player_updated" }
        changed?.add(event.text("object_id"))
            ?: heldEvents.get()?.add(event) ?: broadcast(event)
    }

    val party = DevParty(world, is210) { url }

    init {
        if (partyPlugin) world.guestsAdded()
    }

    private val library get() = world.library
    private val listened = DevStatistics(library)

    private val unloaded = ConcurrentHashMap.newKeySet<String>().apply {
        if (!partyPlugin) add(PARTY)
        if (!tidal) add(TIDAL)
    }
    private val preferences = ConcurrentHashMap<String, JsonObject>()

    fun unloadProvider(instanceId: String) = providersChanged { unloaded += instanceId }

    fun loadProvider(instanceId: String) = providersChanged { unloaded -= instanceId }

    private fun providersChanged(change: () -> Unit) {
        change()
        tellEvent("providers_updated", objectId = null, providersJson(unloaded)) { true }
    }

    /* As switched in the plugin's settings, which loads it anew. */
    fun setGuestAccess(on: Boolean) = providersChanged { party.guestAccess = on }

    /* As saved in another app of this user, who alone is told, and only from 2.11. */
    fun saveHomeLayout(username: String, rows: JsonObject) = devUsers.first { it.username == username }.let { savePreferences(it, JsonObject(preferencesOf(it) + ("discover.rows" to rows))) }

    internal fun preferencesOf(user: DevUser): JsonObject = preferences[user.username] ?: user.preferences

    /* All of them at once, whatever they are. */
    private fun savePreferences(user: DevUser, saved: JsonObject) {
        preferences[user.username] = saved
        if (!is210) tellEvent("user_updated", user.userId, JsonNull) { it.username == user.username }
    }

    private fun tellEvent(name: String, objectId: String?, data: JsonElement, whom: (DevUser) -> Boolean) = tell(
        buildJsonObject {
            put("event", name)
            put("object_id", objectId)
            put("data", data)
        },
        whom,
    )

    var boundPort: Int = port
        private set

    private val commands: Map<String, (JsonObject) -> JsonElement?> = mapOf(
        "players/all" to { args -> world.players(args.bool("return_unavailable") ?: true) },
        "providers" to { _ -> providersJson(unloaded) },
        "providers/manifests" to { _ -> manifestsJson() },
        "providers/icon" to { args -> providerIconJson(args.text("provider"), args.optionalText("variant") ?: "default") },
        "players/cmd/play_pause" to action { args -> world.playerPlayPause(args.text("player_id")) },
        "players/cmd/play" to action { args -> world.playerPlay(args.text("player_id")) },
        "players/cmd/pause" to action { args -> world.playerPause(args.text("player_id")) },
        "players/cmd/stop" to action { args -> world.playerStop(args.text("player_id")) },
        "players/cmd/volume_set" to action { args -> world.volumeSet(args.text("player_id"), args.number("volume_level")) },
        "players/cmd/group_volume_up" to action { args -> world.groupVolumeStep(args.text("player_id"), 1) },
        "players/cmd/group_volume_down" to action { args -> world.groupVolumeStep(args.text("player_id"), -1) },
        "players/cmd/volume_up" to action { args -> world.volumeStep(args.text("player_id"), 1) },
        "players/cmd/volume_down" to action { args -> world.volumeStep(args.text("player_id"), -1) },
        "players/cmd/group_volume_mute" to action { args -> world.groupVolumeMute(args.text("player_id"), args.flag("muted")) },
        "players/cmd/volume_mute" to action { args -> world.volumeMute(args.text("player_id"), args.flag("muted")) },
        "players/cmd/set_members" to action { args ->
            world.setMembers(args.text("target_player"), args.texts("player_ids_to_add"), args.texts("player_ids_to_remove"))
        },
        "players/sleep_timer/get" to { args -> world.sleepTimerGet(args.text("player_id")) },
        "players/sleep_timer/set" to { args ->
            world.sleepTimerSet(args.text("player_id"), args["seconds"]?.let { args.number("seconds") }, args.optionalText("mode"))
        },
        "players/sleep_timer/clear" to action { args -> world.sleepTimerClear(args.text("player_id")) },
        "player_queues/all" to { _ -> world.queues() },
        "player_queues/items" to { args ->
            world.items(args.text("queue_id"), args.number("limit", 500), args.number("offset", 0))
        },
        "player_queues/play_pause" to action { args -> world.queuePlayPause(args.text("queue_id")) },
        "player_queues/pause" to action { args -> world.queuePause(args.text("queue_id")) },
        "player_queues/resume" to action { args -> world.queueResume(args.text("queue_id")) },
        "player_queues/next" to action { args -> world.queueNext(args.text("queue_id")) },
        "player_queues/previous" to action { args -> world.queuePrevious(args.text("queue_id")) },
        "player_queues/skip" to action { args -> world.queueSkip(args.text("queue_id"), args.number("seconds", 10)) },
        "player_queues/seek" to action { args -> world.queueSeek(args.text("queue_id"), args.number("position", 10)) },
        "player_queues/play_index" to action { args ->
            world.queuePlayIndex(args.text("queue_id"), args.primitive("index"), args["seek_position"]?.let { args.number("seek_position") })
        },
        "player_queues/shuffle" to action { args -> world.queueShuffle(args.text("queue_id"), args.flag("shuffle_enabled")) },
        "player_queues/repeat" to action { args -> world.queueRepeat(args.text("queue_id"), args.text("repeat_mode")) },
        "player_queues/autoplay" to action { args -> world.queueAutoplay(args.text("queue_id"), args.flag("autoplay_enabled")) },
        "player_queues/crossfade" to action { args -> world.queueCrossfade(args.text("queue_id"), args.flag("crossfade_enabled")) },
        "player_queues/set_playback_speed" to action { args ->
            world.queueSpeed(args.text("queue_id"), args.primitive("speed").doubleOrNull ?: throw missing("speed"))
        },
        "player_queues/overlay" to action { args -> world.queueAmbientSound(args.text("queue_id"), args.flag("enabled")) },
        "config/player_queues/save" to action { args -> world.queueConfigSave(args.text("queue_id"), args.child("values")) },
        "config/player_queues/get" to { args -> world.queueConfig(args.text("queue_id")) },
        "config/core/get" to { args -> world.coreConfig(args.text("domain")) },
        "config/core/save" to { args -> world.coreConfigSave(args.text("domain"), args.child("values")) },
        "config/players/get" to { args -> world.playerConfig(args.text("player_id")) },
        "config/players/save" to { args -> world.playerConfigSave(args.text("player_id"), args.child("values")) },
        "config/players/dsp/get" to { args -> world.dspConfig(args.text("player_id")) },
        "config/players/dsp/save" to { args -> world.dspConfigSave(args.text("player_id"), args.child("config")) },
        "config/providers/get_value" to { args ->
            if (args.text("instance_id") != PARTY || PARTY in unloaded) throw DevError(999, "No config found for provider id ${args.text("instance_id")}")
            party.setting(args.text("key"))
        },
        "party/url" to { _ -> party.url() },
        "party/player" to { _ -> party.playerId() },
        "auth/scopes" to { _ -> roleScopesJson(is210) },
        "player_queues/move_item" to action { args ->
            world.queueMoveItem(args.text("queue_id"), args.text("queue_item_id"), args.number("pos_shift", 1))
        },
        "player_queues/move_item_end" to action { args -> world.queueMoveItemEnd(args.text("queue_id"), args.text("queue_item_id")) },
        "player_queues/delete_item" to action { args ->
            world.queueDeleteItem(args.text("queue_id"), args.primitive("item_id_or_index"))
        },
        "player_queues/save_as_playlist" to action { args -> world.queueSave(args.text("queue_id"), args.text("name")) },
        "music/playlists/create_playlist" to { args -> createPlaylist(args) },
        "player_queues/clear" to action { args -> world.queueClear(args.text("queue_id")) },
        "player_queues/transfer" to action { args ->
            world.queueTransfer(args.text("source_queue_id"), args.text("target_queue_id"), args.bool("auto_play"))
        },
        "player_queues/play_media" to action { args ->
            val startItem = when (val start = args["start_item"]) {
                is JsonObject -> start.optionalText("item_id")
                else -> args.optionalText("start_item")
            }
            val media = args["media"] ?: throw missing("media")
            val mixes = args.bool("radio_mode") == true
            world.playMedia(args.text("queue_id"), if (mixes) world.asMixes(media) else media, args.optionalText("option"), startItem, args.bool("shuffle"))
        },
        "music/recommendations" to { _ -> library.recommendations() },
        "music/recommendations/items" to { args ->
            val provider = args.text("provider")
            val itemId = args.text("item_id")
            if (flaky && itemId == library.flakyRowId) throw DevError(1, "Provider recommendations is not available")
            library.recommendationItems(provider, itemId).let { if (is210) it else JsonArray(it.take(LIBRARY_ROW_LIMIT)) }
        },
        "music/browse" to { args -> browse(args.optionalText("path")).let { if (is210) it else it.limited(args) } },
        "music/search" to { args ->
            val mediaTypes = args["media_types"]?.let { args.texts("media_types") }
            library.search(args.text("search_query"), mediaTypes, args.number("limit", 25), args["providers"]?.let { args.texts("providers") })
        },
        "music/genres/overview" to { args -> library.genreOverview(args.text("item_id"), args.number("limit", 25)) },
        "music/albums/album_tracks" to { args -> library.albumTracks(args.text("item_id"), args.provider()).childList(args) },
        "music/albums/album_versions" to { args -> library.albumVersions(args.text("item_id"), args.provider()).childList(args) },
        "music/tracks/track_versions" to { args -> library.trackVersions(args.text("item_id"), args.provider()).childList(args) },
        "music/tracks/track_albums" to { args -> library.trackAlbums(args.text("item_id"), args.provider()).childList(args) },
        "music/tracks/similar_tracks" to { args -> library.similarTracks(args.text("item_id"), args.provider()).limited(args) },
        "music/artists/artist_albums" to { args -> artistAlbums(args) },
        "music/artists/top_tracks" to { args -> library.topTracks(args.text("item_id"), args.provider(), withExternal = !is210).childList(args) },
        "music/artists/artist_appears_on" to { args -> library.appearsOn(args.text("item_id"), args.provider()).limited(args) },
        "music/artists/similar_artists" to { args -> library.similarArtists(args.text("item_id"), args.provider()).limited(args) },
        "music/artists/artist_tracks" to { args -> library.artistTracks(args.text("item_id")).childList(args) },
        "music/playlists/playlist_tracks" to { args -> library.playlistTracks(args.text("item_id")).childList(args) },
        "music/podcasts/podcast_episodes" to { args ->
            library.podcastEpisodes(args.text("item_id"), args.provider(), newestFirst = !is210).childList(args)
        },
        "metadata/get_track_lyrics" to { args -> library.trackLyrics(args["track"] as? JsonObject ?: throw missing("track")) },
    ) + libraryKinds.flatMap { kind ->
        listOf(
            "music/$kind/get" to { args: JsonObject -> library.get(kind, args.text("item_id"), args.provider()) },
            "music/$kind/count" to { args: JsonObject -> library.count(kind, args.bool("album_artists_only") ?: false) },
        )
    }

    private val likes = DevLikes(library, perUser = !is210) { event, user -> tell(event) { user == null || it === user } }

    /* 2.10 knows no dislikes: what is not liked is everything else. */
    private fun ofFavorite(user: DevUser, args: JsonObject): (LibraryItem) -> Boolean {
        val favorite = args.bool("favorite") ?: return { true }
        val uris = likes.of(user, favorite || is210)
        return { (it.uri in uris) == (favorite || !is210) }
    }

    /* 2.10 refuses a name that is no safe file name. */
    private fun createPlaylist(args: JsonObject): JsonObject {
        val name = args.text("name")
        val maker = playlistMaker(args.optionalText("provider_instance_or_domain") ?: "builtin") ?: throw DevError(3, "Provider does not support creating playlists")
        if (is210 && listOf("/", "\\", "..").any { it in name }) throw DevError(3, "$name is not a valid Playlist name")
        if ((args.texts("media_types") - "track").isNotEmpty()) throw DevError(3, "Provider only supports tracks in playlists.")
        return library.get("playlists", library.createPlaylist(name, maker))
    }

    private fun addToLibrary(uri: String): JsonObject {
        val (provider, mediaType, itemId) = library.partsOf(uri)
        if (mediaType == "podcast_episode") throw DevError(4, "podcast_episode items can not be library items")
        val item = library.join(uri) ?: return checkNotNull(likes.libraryItem(mediaType, itemId, provider))
        tellEvent("media_item_added", item.text("uri"), item) { true }
        return item
    }

    /* From 2.11 some playlists are one user's own. */
    private fun checkMayManage(user: DevUser, playlistId: String) {
        val playlist = library.playlists.firstOrNull { it.itemId == playlistId } ?: return
        if (playlist.owner != null && playlist.owner != user.userId && !user.isAdmin) throw DevError(22, "Only the owner of ${playlist.name} may change it")
    }

    private fun removeFromLibrary(user: DevUser, mediaType: String, itemId: String): JsonElement? {
        if (mediaType == "playlist") checkMayManage(user, itemId)
        val item = likes.libraryItem(mediaType, itemId, LIBRARY) ?: throw DevError(2, "$mediaType $itemId not found in library")
        val uri = item.text("uri")
        if (uri in likes.of(user)) likes.set(user, uri, null)
        (library.leave(mediaType, itemId) + item).forEach { gone -> tellEvent("media_item_deleted", gone.text("uri"), gone) { true } }
        return null
    }

    /* As the real server reads a provider's library: whatever it finds gone, it tells of the end alone. */
    fun syncWithout(mediaType: String, itemId: String) {
        library.leave(mediaType, itemId)
        tellEvent("music_sync_completed", objectId = null, JsonNull) { true }
    }

    fun update(mediaType: String, itemId: String, change: (JsonObject) -> JsonObject) {
        val item = change(checkNotNull(likes.libraryItem(mediaType, itemId, LIBRARY)))
        tellEvent("media_item_updated", item.text("uri"), item) { true }
    }

    fun dropConnections() = subscribers.forEach { it.outgoing.close() }

    /* Kept for everyone here, while the real server keeps it for the user who asks. */
    private fun mark(user: DevUser, item: JsonObject, played: Boolean): JsonElement? {
        val uri = "${item.text("provider")}://${item.text("media_type")}/${item.text("item_id")}"
        library.spoken(item.text("item_id"), item.text("media_type"))?.mark(played)
        val data = buildJsonObject {
            put("uri", uri)
            put("media_type", item.text("media_type"))
            put("fully_played", played)
            put("seconds_played", 0)
            put("userid", user.userId)
        }
        tellEvent("playlog_updated", uri, data) { true }
        return null
    }

    /* These depend on the user who asks too. */
    private val userCommands: Map<String, (DevUser, JsonObject) -> JsonElement?> = mapOf(
        "music/get_library_item" to { _: DevUser, args: JsonObject -> likes.libraryItem(args.text("media_type"), args.text("item_id"), args.provider()) },
        "players/currently_playing_track" to { _, args ->
            world.playingTrack(args.text("player_id"))?.let { track ->
                val (provider, mediaType, itemId) = library.partsOf(track.uri)
                likes.libraryItem(mediaType, itemId, provider) ?: fullJson(track).takeUnless { args.bool("library_only") == true }
            }
        },
        "music/favorites/set_item" to { user, args ->
            likes.set(user, args.text("item"), args.bool("favorite"))
            null
        },
        "music/favorites/add_item" to { user, args ->
            likes.set(user, args.text("item"), true)
            null
        },
        "music/favorites/remove_item" to { user, args ->
            likes.set(user, "$LIBRARY://${args.text("media_type")}/${args.text("library_item_id")}", null)
            null
        },
        "music/playlists/add_playlist_tracks" to { user, args ->
            checkMayManage(user, args.text("db_playlist_id"))
            library.addToPlaylist(args.text("db_playlist_id"), args.texts("uris"))
            null
        },
        "music/library/add_item" to { _, args -> addToLibrary(args.text("item")) },
        "music/library/remove_item" to { user, args -> removeFromLibrary(user, args.text("media_type"), args.text("library_item_id")) },
        "music/mark_played" to { user, args -> mark(user, args.child("media_item"), played = true) },
        "music/mark_unplayed" to { user, args -> mark(user, args.child("media_item"), played = false) },
    ) + libraryKinds.associate { kind ->
        "music/$kind/library_items" to { user: DevUser, args: JsonObject ->
            library.libraryItems(
                kind,
                limit = args.number("limit", 500),
                offset = args.number("offset", 0),
                orderBy = args.optionalText("order_by") ?: "sort_name",
                albumArtistsOnly = args.bool("album_artists_only") ?: false,
                shown = ofFavorite(user, args),
                providers = args.providers(),
                seed = args["random_seed"]?.takeUnless { is210 }?.let { args.number("random_seed") },
                refusesUnknownOrder = !is210,
            )
        }
    } + listOf("artists", "albums", "tracks").associate { kind ->
        "music/$kind/letter_index" to { user: DevUser, args: JsonObject ->
            library.letterIndex(
                kind,
                args.optionalText("sort_field"),
                descending = args.optionalText("sort_direction") == "desc",
                albumArtistsOnly = args.bool("album_artists_only") ?: false,
                shown = ofFavorite(user, args),
                providers = args.providers(),
            )
        }
    }

    /* These answer about the user who asks. */
    private val statisticsCommands: Map<String, (DevUser, JsonObject) -> JsonElement> = mapOf(
        "statistics/plays_over_time" to { user, args ->
            listened.playsOverTime(user.username, args.period(), args.optionalText("granularity") ?: "day", args.optionalText("timezone") ?: "UTC")
        },
        "statistics/top_items" to { user, args ->
            listened.topItems(user.username, args.period(), args.text("media_type"), args.number("limit", 50))
        },
        "statistics/listening_time" to { user, args ->
            listened.listeningTime(user.username, args.period(), args.optionalText("group_by") ?: "artist", args.number("limit", 10))
        },
    )

    private val from211 = statisticsCommands.keys + listOf("artists", "albums", "tracks").map { "music/$it/letter_index" } +
        setOf("music/favorites/set_item", "music/artists/artist_appears_on", "players/currently_playing_track")

    private val sessionCommands = setOf("auth", "auth/login", "auth/logout", "auth/me", "auth/user/update", "time")

    /* What the real server answers only once the music has started, up to a minute later; it goes on with other commands meanwhile. */
    private val playbackCommands = setOf("players/cmd/play", "players/cmd/play_pause") +
        listOf("play_media", "play_index", "play_pause", "resume", "next", "previous", "seek", "skip", "transfer").map { "player_queues/$it" }
    private val readCommands =
        sessionCommands + setOf("auth/providers", "auth/signin_methods", "auth/authorization_url", "auth/exchange", "auth/device/start", "auth/device/poll", "auth/device/get", "auth/scopes", "config/players/get", "config/player_queues/get", "config/core/get", "players/all", "players/currently_playing_track", "providers", "providers/manifests", "providers/icon", "config/providers/get_value", "party/url", "party/player", "player_queues/all", "player_queues/items", "metadata/get_track_lyrics")

    fun start() {
        val started = embeddedServer(CIO, port = port, host = "127.0.0.1") { module() }.start(wait = false)
        server = started
        boundPort = runBlocking { started.engine.resolvedConnectors().first().port }
        background.launch {
            while (isActive) {
                world.tick(naming = NAMING_SECONDS)
                delay(250.milliseconds)
            }
        }
    }

    fun stop() {
        background.cancel()
        server?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        server = null
    }

    private val url get() = "http://127.0.0.1:$boundPort"

    private fun hello() = buildJsonObject {
        put("server_id", serverId)
        put("server_version", serverVersion)
        put("schema_version", schema)
        put("min_supported_schema_version", 28)
        put("base_url", url)
        put("homeassistant_addon", false)
        put("onboard_done", true)
        put("name", "CasaAmp Dev")
        put("status", "running")
        put("internal_url", url)
        put("external_url", JsonNull)
        put("has_remote_access", false)
    }

    private fun Application.module() {
        install(WebSockets) { pingPeriodMillis = 25.seconds.inWholeMilliseconds }
        routing {
            get("/info") {
                call.response.header("Access-Control-Allow-Origin", "*")
                call.respondText(hello().toString(), ContentType.Application.Json)
            }
            get("/imageproxy/{id...}") { serveImage(call) }
            post("/auth/login") { httpLogin(call) }
            options("/auth/login") {
                call.cors("GET, POST, OPTIONS")
                call.response.header("Access-Control-Max-Age", "86400")
                call.respond(HttpStatusCode.OK, "")
            }
            with(signIns) { pages() }
            webSocket("/ws") { converse(this) }
        }
    }

    private fun ApplicationCall.cors(methods: String) {
        response.header("Access-Control-Allow-Origin", "*")
        response.header("Access-Control-Allow-Methods", methods)
        response.header("Access-Control-Allow-Headers", "Content-Type, Authorization")
    }

    /* The real server's HTTP login (webserver controller `_handle_auth_login`), which a browser on another device calls. */
    private suspend fun httpLogin(call: ApplicationCall) {
        call.cors("POST, OPTIONS")
        val body = runCatching { Json.parseToJsonElement(call.receiveText()) as? JsonObject }.getOrNull()
            ?: return call.respondText("Invalid request body", status = HttpStatusCode.BadRequest)
        val credentials = body["credentials"] as? JsonObject ?: JsonObject(emptyMap())
        val reply = login(credentials)
        val accepted = (reply["success"] as? JsonPrimitive)?.booleanOrNull == true
        println("http auth/login ${if (accepted) "accepted" else "refused"}")
        val answer = if (accepted) {
            buildJsonObject {
                put("success", true)
                put("token", reply.getValue("access_token"))
                put("user", reply.getValue("user"))
            }
        } else {
            reply
        }
        call.respondText(answer.toString(), ContentType.Application.Json, if (accepted) HttpStatusCode.OK else HttpStatusCode.Unauthorized)
    }

    private suspend fun serveImage(call: ApplicationCall) {
        val id = call.parameters.getAll("id").orEmpty().joinToString("/").trimEnd('/').lowercase()
        if (!hexId.matches(id)) return call.respondText("Invalid image id", status = HttpStatusCode.BadRequest)
        val size = call.request.queryParameters["size"]?.let { it.toIntOrNull() ?: -1 } ?: 0
        if (size !in imageSizes) return call.respondText("Unsupported size $size", status = HttpStatusCode.BadRequest)
        if (id != GUEST_AVATAR_ID && !world.hasImage(id)) return call.respondText("Image not found", status = HttpStatusCode.NotFound)
        if (musicDelayMillis > 0) wait(musicDelayMillis)
        call.response.header("Cache-Control", "max-age=31536000")
        call.response.header("Access-Control-Allow-Origin", "*")
        call.respondBytes(coverPng(id, if (id == GUEST_AVATAR_ID) Cover.POSTER else world.cover(id), if (size == 0) ORIGINAL_IMAGE_SIZE else size), ContentType.Image.PNG)
    }

    private suspend fun converse(socket: DefaultWebSocketServerSession) {
        val connection = Connection(socket.call.request.headers["Host"] ?: "127.0.0.1:$boundPort")
        val writer = socket.launch {
            for (text in connection.outgoing) socket.send(Frame.Text(text))
            socket.close()
        }
        connection.outgoing.trySend(hello().toString())
        try {
            for (frame in socket.incoming) {
                if (frame is Frame.Text) answer(connection, frame.readText())
            }
        } finally {
            subscribers.remove(connection)
            connection.outgoing.close()
            writer.join()
        }
    }

    private fun answer(connection: Connection, text: String) {
        val message = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
        val messageId = (message["message_id"] as? JsonPrimitive)?.content ?: return
        val command = (message["command"] as? JsonPrimitive)?.content.orEmpty()
        val args = message["args"] as? JsonObject ?: JsonObject(emptyMap())
        if (beforePlayback == null || command !in playbackCommands) return answer(connection, messageId, command) { carryOut(connection, messageId, command, args) }
        background.launch {
            answer(connection, messageId, command) {
                beforePlayback(command)
                carryOut(connection, messageId, command, args)
            }
        }
    }

    /* An Error too gets a reply, and the connection stays. */
    private inline fun answer(connection: Connection, messageId: String, command: String, carryOut: () -> Unit) = try {
        carryOut()
    } catch (e: Throwable) {
        println("$command failed: $e")
        connection.outgoing.trySend(failure(messageId, 999, e.toString()).toString())
        Unit
    }

    private fun carryOut(connection: Connection, messageId: String, command: String, args: JsonObject) {
        if (command !in readCommands && (!command.startsWith("music/") || command.startsWith("music/favorites/") || listOf("add_", "create_", "remove_", "mark_").any { it in command }) && command !in statisticsCommands) println("$command $args")
        val changed = mutableSetOf<String>()
        val held = if (eventDelayMillis > 0) mutableListOf<JsonObject>() else null
        heldEvents.set(held)
        changedPlayers.set(changed)
        val replies = try {
            results(messageId, command, execute(connection, command, args))
        } catch (e: DevError) {
            listOf(failure(messageId, e.code, e.message))
        } catch (e: Exception) {
            listOf(failure(messageId, 999, e.message))
        } finally {
            heldEvents.remove()
            changedPlayers.remove()
        }
        val send = { replies.forEach { connection.outgoing.trySend(it.toString()) } }
        if (musicDelayMillis > 0 && (command.startsWith("music/") || command in statisticsCommands)) {
            background.launch {
                wait(musicDelayMillis)
                send()
            }
        } else {
            send()
        }
        if (held == null) {
            world.tellOfPlayers(changed)
        } else if (held.isNotEmpty() || changed.isNotEmpty()) {
            background.launch {
                wait(eventDelayMillis)
                held.forEach(::broadcast)
                world.tellOfPlayers(changed)
            }
        }
        if (command == "auth/logout" && "result" in replies.last()) disconnectToken(connection.token)
    }

    /* 2.10 has no folder of the rows of Home, and takes no limit for any folder. */
    private fun browse(path: String?): JsonArray = when {
        path.isNullOrEmpty() || path == "root" -> library.folders.root(unloaded)
        !is210 && path.startsWith(DISCOVER) -> library.browseRow(path)
        else -> library.folders.list(path, unloaded)
    }

    /* 2.10 takes no limit for these lists and ignores one. */
    private fun JsonArray.childList(args: JsonObject): JsonArray = if (is210) this else limited(args)

    /* A service lists the newest releases first, a page of them at a time. 2.10 stops after the first; 2.11 loads up to
       two more for a request past the ones it has, and only for one sorted newest first. */
    private fun artistAlbums(args: JsonObject): JsonArray {
        val all = library.artistAlbums(args.text("item_id"), args.provider())
        if (args.provider() == LIBRARY) return all.childList(args)
        val offset = args.number("offset", 0)
        val newestFirst = args.optionalText("sort_field") == "release_date" && args.optionalText("sort_direction") == "desc"
        val loaded = if (is210 || offset == 0 || !newestFirst) RELEASES_PAGE else offset + 2 * RELEASES_PAGE
        return JsonArray(all.take(loaded)).childList(args)
    }

    /* As the real server: `playlist_tracks` and `podcast_episodes` are generators in 2.10, whose list goes out in partial replies of 500,
       always followed by a final reply with the rest (possibly empty). 2.11 sends one reply. */
    private fun results(messageId: String, command: String, result: JsonElement?): List<JsonObject> {
        fun reply(value: JsonElement?, partial: Boolean) = buildJsonObject {
            put("message_id", messageId)
            put("result", value ?: JsonNull)
            put("partial", partial)
        }
        if (!is210 || command !in chunkedCommands || result !is JsonArray) return listOf(reply(result, partial = false))
        val full = result.size / CHUNK_SIZE
        val partials = (0 until full).map { chunk ->
            reply(JsonArray(result.subList(chunk * CHUNK_SIZE, (chunk + 1) * CHUNK_SIZE)), partial = true)
        }
        return partials + reply(JsonArray(result.drop(full * CHUNK_SIZE)), partial = false)
    }

    /* Every other event of this server is about one player or its queue. */
    private fun broadcast(event: JsonObject) {
        val playerId = event.optionalText("object_id")
        val told = event["data"]?.let { JsonObject(event + ("data" to asQueued(it))) } ?: event
        tell(told) { it.sees(playerId) }
    }

    /* The real server fills a queue with the favorites of the user who queues, and sends them so to everyone. */
    private val queuedBy = ConcurrentHashMap<String, DevUser>()

    private fun asQueued(json: JsonElement): JsonElement = when (json) {
        is JsonArray -> JsonArray(json.map(::asQueued))
        is JsonObject -> json.optionalText("queue_id")?.let { likes.shown(json, queuedBy[it] ?: devUsers.first { user -> user.username == DEV_USERNAME }) } ?: json
        else -> json
    }

    private fun tell(event: JsonObject, whom: (DevUser) -> Boolean) =
        subscribers.filter { it.user?.let(whom) == true }.forEach { it.outgoing.trySend(event.toString()) }

    private fun failure(messageId: String, code: Int, details: String?) = buildJsonObject {
        put("message_id", messageId)
        put("error_code", code)
        put("details", details)
    }

    private fun execute(connection: Connection, command: String, args: JsonObject): JsonElement? {
        if (command in signIns.openCommands) return signIns.answer(command, args, connection.host, connection.user)
        if (command !in sessionCommands && command !in signIns.userCommands && command !in commands && command !in userCommands && command !in statisticsCommands || is210 && command in from211 || command.startsWith("$PARTY/") && PARTY in unloaded) throw DevError(12, "Invalid command: $command")
        return when (command) {
            "time" -> JsonPrimitive(now())
            "auth/login" -> login(args)
            "auth" -> authenticate(connection, args)
            else -> {
                if (connection.token == null) throw DevError(20, "Authentication required")
                if (command == "auth/logout") {
                    revokedTokens += connection.token!!
                    null
                } else if (command == "auth/me") {
                    shownUser(connection.user!!)
                } else if (command == "auth/user/update") {
                    val user = connection.user!!
                    if ((args.optionalText("user_id") ?: user.userId) != user.userId) throw DevError(22, "The users.manage scope is required to update other users")
                    (args["preferences"] as? JsonObject)?.let { savePreferences(user, it) }
                    shownUser(user)
                } else if (command in signIns.userCommands) {
                    signIns.answer(command, args, connection.host, connection.user)
                } else {
                    if (!connection.user!!.mayRun(command, is210)) throw DevError(22, "This command requires another scope")
                    val user = connection.user!!
                    if (!user.mayReach(command, args.optionalText("queue_id") ?: args.optionalText("player_id"))) {
                        throw DevError(22, "${user.username} does not have access to this player")
                    }
                    if (command == "player_queues/play_media") queuedBy[args.text("queue_id")] = user
                    val answer = statisticsCommands[command]?.invoke(user, args)
                        ?: userCommands[command]?.let { return likes.shown(it(user, args), user) }
                        ?: user.visible(command, commands.getValue(command)(args))
                    if (command.startsWith("player_queues/")) answer?.let(::asQueued) else likes.shown(answer, user)
                }
            }
        }
    }

    private fun shownUser(user: DevUser) = user.json(url, preferencesOf(user))

    private fun login(args: JsonObject): JsonObject {
        val username = (args["username"] as? JsonPrimitive)?.content
        val password = (args["password"] as? JsonPrimitive)?.content
        val user = devUsers.firstOrNull { it.accepts(username, password) }
        return if (user == null || signIns.refusesPasswordOf(user)) {
            buildJsonObject {
                put("success", false)
                put("error", if (user == null) "Invalid username or password" else "Password sign-in is disabled")
            }
        } else {
            session(user)
        }
    }

    private fun session(user: DevUser): JsonObject = buildJsonObject {
        put("success", true)
        put("access_token", user.newToken(tokenPrefix))
        put("user", JsonObject(shownUser(user) - "avatar_url"))
    }

    private fun authenticate(connection: Connection, args: JsonObject): JsonObject {
        val token = (args["token"] as? JsonPrimitive ?: args["access_token"] as? JsonPrimitive)?.content
            ?: throw DevError(20, "Authentication required")
        if (!token.startsWith(tokenPrefix) || token in revokedTokens) throw DevError(23, "Invalid token")
        val user = devUsers.first { it.owns(token, tokenPrefix) }
        connection.token = token
        connection.user = user
        subscribers += connection
        return buildJsonObject {
            put("authenticated", true)
            put("user", shownUser(user))
        }
    }

    private fun disconnectToken(token: String?) {
        subscribers.filter { it.token == token }.forEach { connection ->
            subscribers.remove(connection)
            connection.outgoing.close()
        }
    }
}

private fun missing(name: String) = DevError(3, "Missing argument: $name")

private fun JsonObject.primitive(name: String): JsonPrimitive = this[name] as? JsonPrimitive ?: throw missing(name)

private fun JsonObject.child(name: String): JsonObject = this[name] as? JsonObject ?: throw missing(name)

private fun JsonObject.text(name: String): String = primitive(name).takeIf { it.isString }?.content ?: throw missing(name)

private fun JsonObject.optionalText(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

/* A provider is named by its instance id or its domain; the library is the default. */
private fun JsonObject.provider(): String = when (val named = optionalText("provider_instance_id_or_domain")) {
    null, LIBRARY -> LIBRARY
    "spotify" -> SPOTIFY
    else -> named
}

/* One instance id or a list of them. */
private fun JsonObject.providers(): List<String> = optionalText("provider")?.let(::listOf) ?: texts("provider")

private fun JsonObject.period(): String = optionalText("period") ?: "week"

private fun JsonObject.texts(name: String): List<String> =
    (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }

private fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.flag(name: String): Boolean = bool(name) ?: throw missing(name)

private fun action(block: (JsonObject) -> Unit): (JsonObject) -> JsonElement? = { args ->
    block(args)
    null
}

private fun JsonObject.number(name: String, default: Int? = null): Int =
    (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: default ?: throw missing(name)

/* As Music Assistant 2.11: 500 items unless the limit says otherwise, and 0 is all of them. */
private fun JsonArray.limited(args: JsonObject): JsonArray {
    val rest = drop(args.number("offset", 0))
    val limit = args.number("limit", CHUNK_SIZE)
    return JsonArray(if (limit == 0) rest else rest.take(limit))
}

const val DEV_SERVER_ID = "casaamp-dev-0000000000000001"
private const val DEV_SERVER_VERSION = "2.10.16"

fun main() {
    val server = DevServer(
        port = System.getenv("CASAAMP_DEV_PORT")?.toIntOrNull() ?: 8095,
        bigQueue = System.getenv("CASAAMP_DEV_BIG_QUEUE") == "1",
        bigLibrary = System.getenv("CASAAMP_DEV_BIG_LIBRARY") == "1",
        noSpoken = System.getenv("CASAAMP_DEV_NO_SPOKEN") == "1",
        eventDelayMillis = System.getenv("CASAAMP_DEV_EVENT_DELAY_MS")?.toLongOrNull() ?: 0,
        musicDelayMillis = if (System.getenv("CASAAMP_DEV_SLOW") == "1") SLOW_MUSIC_MILLIS else 0,
        flaky = System.getenv("CASAAMP_DEV_FLAKY") == "1",
        partyPlugin = System.getenv("CASAAMP_DEV_PARTY") == "1",
        tidal = System.getenv("CASAAMP_DEV_TIDAL") == "1",
        tokenEpoch = System.getenv("CASAAMP_DEV_TOKEN_EPOCH").orEmpty(),
        serverId = System.getenv("CASAAMP_DEV_SERVER_ID") ?: DEV_SERVER_ID,
        serverVersion = System.getenv("CASAAMP_DEV_SERVER_VERSION") ?: DEV_SERVER_VERSION,
        bufferSeconds = (System.getenv("CASAAMP_DEV_BUFFER_MS")?.toLongOrNull() ?: 0) / 1_000.0,
        passwords = System.getenv("CASAAMP_DEV_NO_PASSWORD") != "1",
        homeAssistant = System.getenv("CASAAMP_DEV_HOME_ASSISTANT") == "1" || System.getenv("CASAAMP_DEV_NO_PASSWORD") == "1",
        approvalSeconds = System.getenv("CASAAMP_DEV_APPROVAL_SECONDS")?.toIntOrNull() ?: DEV_APPROVAL_SECONDS,
    )
    server.start()
    Runtime.getRuntime().addShutdownHook(Thread(server::stop))
    println("CasaAmp dev server on http://127.0.0.1:${server.boundPort} (emulator: http://10.0.2.2:${server.boundPort})")
    println("Sign in as $DEV_USERNAME / $DEV_PASSWORD, $DEV_GUEST_USERNAME / $DEV_GUEST_PASSWORD or $DEV_VISITOR_USERNAME / $DEV_VISITOR_PASSWORD. Stop with Ctrl+C.")
    CountDownLatch(1).await()
}
