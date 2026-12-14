package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.UUID
import kotlin.random.Random

class DevError(val code: Int, details: String) : Exception(details)

private const val SPEAKERS_PROVIDER = "dev_speakers"
private const val WEB_PROVIDER = "dev_web"
private const val LIBRARY = "library"
private const val IMAGE_PROVIDER = "dev_library"
private const val STREAM_SERVER = "http://127.0.0.1:8097"

private val speakerFeatures = listOf("pause", "seek", "next_previous", "play_media", "set_members", "volume_set", "volume_mute")
private val webFeatures = speakerFeatures - "set_members"

private enum class State(val wire: String) { IDLE("idle"), PAUSED("paused"), PLAYING("playing") }

private data class Format(val contentType: String, val sampleRate: Int, val bitDepth: Int)

private val formats = listOf(Format("flac", 44_100, 16), Format("flac", 48_000, 24), Format("flac", 96_000, 24))

private class Named(val id: String, val name: String)

private class Track(
    val itemId: String,
    val title: String,
    val artist: Named,
    val album: Named,
    val trackNumber: Int,
    val duration: Int,
    val format: Format,
) {
    val imagePath = "covers/$itemId.png"
    val proxyId = sha256("$IMAGE_PROVIDER/$imagePath")
}

private class Item(val queueItemId: String, val track: Track)

private class Speaker(
    val playerId: String,
    val name: String,
    val provider: String = SPEAKERS_PROVIDER,
    val available: Boolean = true,
    val hideInUi: Boolean = false,
    val private: Boolean = false,
    val canGroupWith: List<String> = emptyList(),
    val features: List<String> = speakerFeatures,
    var volume: Int,
) {
    var muted = false
    var groupMembers: List<String> = emptyList()
    var syncedTo: String? = null
    val activeSource: String get() = syncedTo ?: playerId
}

private class Queue(val queueId: String, val items: MutableList<Item> = mutableListOf()) {
    var currentIndex: Int? = null
    var state = State.IDLE
    var elapsed = 0.0
    var lastUpdated = 0.0
    var shuffle = false
    var repeat = "off"
    val current: Item? get() = currentIndex?.let(items::getOrNull)

    fun position(at: Double) = if (state == State.PLAYING) elapsed + (at - lastUpdated) else elapsed
}

private fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/* Every name below is invented for the dev server; none is a real artist, album or song. */
private val artists = listOf(
    Named("901", "The Brindlewick Orchestra"),
    Named("902", "Hollin Vey"),
    Named("903", "Corvin Ashgrove Trio"),
    Named("904", "Saffa Quillon"),
    Named("905", "Oskar Vellmond"),
)
private val albums = listOf(
    Named("801", "Lanterns Over Quill Bay"),
    Named("802", "Paper Tides of Ostrel"),
    Named("803", "Small Hours in Velmora"),
    Named("804", "Static Orchards"),
    Named("805", "Twelve Hundred Small Studies"),
)
private val adjectives = listOf("Copper", "Slow", "Hollow", "Velvet", "Northern", "Folded", "Quiet", "Amber", "Glass", "Distant")
private val nouns = listOf("Orchard", "Harbour", "Window", "Comet", "Staircase", "Meridian", "Kettle", "Ferry", "Thimble", "Weather")

class DevWorld(
    bigQueue: Boolean = false,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
    private val emit: (JsonObject) -> Unit = {},
) {
    private val lock = Any()
    private var trackCount = 0
    private val tracksByProxyId = mutableMapOf<String, Track>()

    private val speakers = listOf(
        Speaker(LIVING_ROOM, "Living Room", canGroupWith = listOf(SPEAKERS_PROVIDER), volume = 35),
        Speaker(KITCHEN, "Kitchen", canGroupWith = listOf(LIVING_ROOM, BEDROOM), volume = 20),
        Speaker(BEDROOM, "Bedroom", canGroupWith = listOf(SPEAKERS_PROVIDER), volume = 15),
        Speaker(OFFICE, "Office", available = false, canGroupWith = listOf(SPEAKERS_PROVIDER), volume = 40),
        Speaker(GARAGE, "Garage Subwoofer", hideInUi = true, volume = 50),
        Speaker(WEB_PLAYER, "Lobby Web Player", provider = WEB_PROVIDER, private = true, features = webFeatures, volume = 100),
    ).associateBy { it.playerId }

    private val queues = speakers.keys.associateWith { Queue(it) }

    init {
        val started = now()
        queues.getValue(LIVING_ROOM).apply {
            items += (0 until 14).map { newItem(it % 2, it / 2 + 1) }
            currentIndex = 3
            state = State.PLAYING
            lastUpdated = started
        }
        queues.getValue(BEDROOM).apply {
            items += (0 until 6).map { newItem(2, it + 1) }
            currentIndex = 1
            state = State.PAUSED
            elapsed = 12.0
            lastUpdated = started
        }
        if (bigQueue) {
            queues.getValue(KITCHEN).apply {
                items += (0 until 1_200).map { newItem(4, it + 1, "Study No. ${it + 1}") }
                currentIndex = 640
                lastUpdated = started
            }
        }
    }

    private fun newItem(albumIndex: Int, trackNumber: Int, title: String? = null): Item {
        val n = trackCount++
        val track = Track(
            itemId = "${1001 + n}",
            title = title ?: "${adjectives[n % adjectives.size]} ${nouns[(n / adjectives.size + n) % nouns.size]}",
            artist = artists[albumIndex],
            album = albums[albumIndex],
            trackNumber = trackNumber,
            duration = 25 + (n * 7) % 16,
            format = formats[n % formats.size],
        )
        tracksByProxyId[track.proxyId] = track
        return Item(UUID.randomUUID().toString().replace("-", ""), track)
    }

    fun hasImage(proxyId: String): Boolean = synchronized(lock) { proxyId in tracksByProxyId }

    fun players(returnUnavailable: Boolean = true): JsonArray = synchronized(lock) {
        JsonArray(speakers.values.filter { returnUnavailable || it.available }.map(::playerJson))
    }

    fun queues(): JsonArray = synchronized(lock) { JsonArray(queues.values.map(::queueJson)) }

    fun items(queueId: String, limit: Int, offset: Int): JsonArray = synchronized(lock) {
        val queue = queues[queueId] ?: return@synchronized JsonArray(emptyList())
        JsonArray(
            queue.items.withIndex().drop(offset.coerceAtLeast(0)).take(limit.coerceAtLeast(0))
                .map { (index, item) -> itemJson(queue.queueId, item, index) },
        )
    }

    fun tick() = synchronized(lock) {
        val at = now()
        queues.values.filter { it.state == State.PLAYING }.forEach { queue -> advanceFinished(queue, at) }
    }

    private fun advanceFinished(queue: Queue, at: Double) {
        var changed = false
        while (queue.state == State.PLAYING) {
            val duration = queue.current?.track?.duration ?: break
            if (queue.position(at) < duration) break
            val endedAt = queue.lastUpdated + (duration - queue.elapsed)
            val index = queue.currentIndex!!
            val next = when {
                queue.repeat == "one" -> index
                index + 1 < queue.items.size -> index + 1
                queue.repeat == "all" -> 0
                else -> null
            }
            if (next == null) {
                queue.state = State.IDLE
                queue.elapsed = 0.0
            } else {
                queue.currentIndex = next
                queue.elapsed = 0.0
            }
            queue.lastUpdated = endedAt
            changed = true
        }
        if (changed) {
            queueUpdated(queue)
            queueTimeUpdated(queue)
            playersOf(queue).forEach(::playerUpdated)
        }
    }

    fun queuePlayPause(queueId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        if (queue.state == State.PLAYING) pause(queue) else play(queue)
    }

    fun queueNext(queueId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        val index = queue.currentIndex ?: throw DevError(8, "Queue is empty")
        val next = when {
            index + 1 < queue.items.size -> index + 1
            queue.repeat == "all" -> 0
            else -> throw DevError(8, "No more tracks left in the queue.")
        }
        startAt(queue, next)
    }

    fun queuePrevious(queueId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        val index = queue.currentIndex ?: throw DevError(8, "Queue is empty")
        startAt(queue, (index - 1).coerceAtLeast(0))
    }

    fun queuePlayIndex(queueId: String, index: JsonPrimitive, seekPosition: Int) = synchronized(lock) {
        val queue = controllable(queueId)
        val position = indexOf(queue, index) ?: throw DevError(999, "Item $index not found in queue")
        startAt(queue, position, seekPosition.toDouble())
    }

    fun queueSkip(queueId: String, seconds: Int) = synchronized(lock) {
        val queue = controllable(queueId)
        seekTo(queue, (queue.position(now()) + seconds).toInt())
    }

    fun queueSeek(queueId: String, position: Int) = synchronized(lock) { seekTo(controllable(queueId), position) }

    fun queueShuffle(queueId: String, enabled: Boolean) = synchronized(lock) {
        val queue = controllable(queueId)
        val reorder = enabled && !queue.shuffle
        queue.shuffle = enabled
        if (reorder) {
            val upcoming = (queue.currentIndex ?: -1) + 1
            if (upcoming < queue.items.size) {
                val shuffled = queue.items.subList(upcoming, queue.items.size).shuffled(Random(queue.items.size))
                shuffled.forEachIndexed { i, item -> queue.items[upcoming + i] = item }
            }
            queueItemsUpdated(queue)
        } else {
            queueUpdated(queue)
        }
    }

    fun queueRepeat(queueId: String, mode: String) = synchronized(lock) {
        val queue = controllable(queueId)
        if (mode !in setOf("off", "one", "all")) throw DevError(3, "Invalid repeat mode: $mode")
        queue.repeat = mode
        queueUpdated(queue)
    }

    fun queueMoveItem(queueId: String, queueItemId: String, shift: Int) = synchronized(lock) {
        val queue = controllable(queueId)
        val from = queue.items.indexOfFirst { it.queueItemId == queueItemId }
        if (from < 0) throw DevError(999, "Item $queueItemId not found in queue")
        val firstUpcoming = (queue.currentIndex ?: -1) + 1
        if (from < firstUpcoming) throw DevError(999, "Cannot move an item that is already played or buffered")
        val to = (if (shift == 0) firstUpcoming else from + shift).coerceIn(firstUpcoming, queue.items.size - 1)
        queue.items.add(to, queue.items.removeAt(from))
        queueItemsUpdated(queue)
    }

    fun queueDeleteItem(queueId: String, itemIdOrIndex: JsonPrimitive) = synchronized(lock) {
        val queue = controllable(queueId)
        val index = indexOf(queue, itemIdOrIndex) ?: return@synchronized
        if (index <= (queue.currentIndex ?: -1)) return@synchronized
        queue.items.removeAt(index)
        queueItemsUpdated(queue)
    }

    fun queueClear(queueId: String) = synchronized(lock) { clear(controllable(queueId)) }

    fun queueTransfer(sourceQueueId: String, targetQueueId: String, autoPlay: Boolean?) = synchronized(lock) {
        val source = controllable(sourceQueueId)
        val target = controllable(targetQueueId)
        if (source === target) return@synchronized
        if (source.items.isEmpty()) throw DevError(8, "Queue is empty")
        val playing = autoPlay ?: (source.state == State.PLAYING)
        val at = now()
        target.items.clear()
        target.items += source.items
        target.currentIndex = source.currentIndex
        target.elapsed = source.position(at)
        target.lastUpdated = at
        target.shuffle = source.shuffle
        target.repeat = source.repeat
        target.state = when {
            playing -> State.PLAYING
            target.currentIndex != null -> State.PAUSED
            else -> State.IDLE
        }
        queueItemsUpdated(target)
        queueTimeUpdated(target)
        playersOf(target).forEach(::playerUpdated)
        clear(source)
    }

    fun setMembers(targetId: String, add: List<String>, remove: List<String>) = synchronized(lock) {
        val target = usable(targetId)
        if ("set_members" !in target.features) throw DevError(9, "Player ${target.name} does not support grouping")
        val touched = linkedSetOf(target)
        add.filter { it != targetId }.map(::usable).forEach { child ->
            if (child.playerId !in target.canGroupWith && child.provider !in target.canGroupWith) {
                throw DevError(9, "Player ${child.name} can not be grouped with ${target.name}")
            }
            child.syncedTo?.let { speakers.getValue(it) }?.let { old ->
                leave(old, child)
                touched += old
            }
            speakers.values.filter { it.syncedTo == child.playerId }.forEach { follower ->
                follower.syncedTo = null
                touched += follower
            }
            child.groupMembers = emptyList()
            queues.getValue(child.playerId).takeIf { it.state == State.PLAYING }?.let(::pause)
            child.syncedTo = target.playerId
            touched += child
        }
        remove.mapNotNull(speakers::get).filter { it.syncedTo == target.playerId }.forEach { child ->
            child.syncedTo = null
            touched += child
        }
        val members = speakers.values.filter { it.syncedTo == target.playerId }.map { it.playerId }
        target.groupMembers = if (members.isEmpty()) emptyList() else listOf(target.playerId) + members
        touched.forEach(::playerUpdated)
    }

    fun volumeSet(playerId: String, level: Int) = synchronized(lock) {
        val player = usable(playerId)
        if ("volume_set" !in player.features) throw DevError(9, "Player ${player.name} does not support volume")
        player.volume = level.coerceIn(0, 100)
        playerUpdated(player)
    }

    fun volumeMute(playerId: String, muted: Boolean) = synchronized(lock) {
        val player = usable(playerId)
        if ("volume_mute" !in player.features) throw DevError(9, "Player ${player.name} does not support mute")
        player.muted = muted
        playerUpdated(player)
    }

    fun playerPlayPause(playerId: String) = synchronized(lock) {
        val queue = controllable(usable(playerId).activeSource)
        if (queue.state == State.PLAYING) pause(queue) else play(queue)
    }

    private fun leave(leader: Speaker, child: Speaker) {
        child.syncedTo = null
        val members = speakers.values.filter { it.syncedTo == leader.playerId }.map { it.playerId }
        leader.groupMembers = if (members.isEmpty()) emptyList() else listOf(leader.playerId) + members
    }

    private fun usable(playerId: String): Speaker {
        val player = speakers[playerId] ?: throw DevError(10, "Player $playerId is not available")
        if (!player.available) throw DevError(10, "Player ${player.name} is not available")
        return player
    }

    private fun controllable(queueId: String): Queue {
        val queue = queues[queueId] ?: throw DevError(10, "Queue $queueId is not available")
        usable(queueId)
        return queue
    }

    private fun indexOf(queue: Queue, itemIdOrIndex: JsonPrimitive): Int? =
        if (itemIdOrIndex.isString) {
            queue.items.indexOfFirst { it.queueItemId == itemIdOrIndex.content }.takeIf { it >= 0 }
        } else {
            itemIdOrIndex.intOrNull?.takeIf { it in queue.items.indices }
        }

    private fun play(queue: Queue) {
        when {
            queue.items.isEmpty() -> throw DevError(8, "Queue is empty")
            queue.currentIndex == null -> startAt(queue, 0)
            else -> {
                queue.state = State.PLAYING
                queue.lastUpdated = now()
                queueUpdated(queue)
                queueTimeUpdated(queue)
                playersOf(queue).forEach(::playerUpdated)
            }
        }
    }

    private fun pause(queue: Queue) {
        val at = now()
        queue.elapsed = queue.position(at)
        queue.lastUpdated = at
        queue.state = State.PAUSED
        queueUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    private fun startAt(queue: Queue, index: Int, position: Double = 0.0) {
        queue.currentIndex = index
        queue.elapsed = position
        queue.lastUpdated = now()
        queue.state = State.PLAYING
        queueUpdated(queue)
        queueTimeUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    /* Like the real server, a queue seek restarts the current item at the position, so it resumes a paused queue. */
    private fun seekTo(queue: Queue, position: Int) {
        val duration = queue.current?.track?.duration ?: throw DevError(12, "Queue has no item to seek in")
        if (position > duration) throw DevError(12, "Position $position exceeds the item duration $duration")
        val wasPlaying = queue.state == State.PLAYING
        queue.elapsed = position.coerceAtLeast(0).toDouble()
        queue.lastUpdated = now()
        queue.state = State.PLAYING
        if (!wasPlaying) {
            queueUpdated(queue)
            playersOf(queue).forEach(::playerUpdated)
        }
        queueTimeUpdated(queue)
    }

    private fun clear(queue: Queue) {
        queue.items.clear()
        queue.currentIndex = null
        queue.state = State.IDLE
        queue.elapsed = 0.0
        queue.lastUpdated = now()
        queue.shuffle = false
        queueItemsUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    private fun playersOf(queue: Queue) = speakers.values.filter { it.activeSource == queue.queueId }

    private fun playerUpdated(player: Speaker) = event("player_updated", player.playerId, playerJson(player))

    private fun queueUpdated(queue: Queue) = event("queue_updated", queue.queueId, queueJson(queue))

    private fun queueItemsUpdated(queue: Queue) {
        event("queue_items_updated", queue.queueId, queueJson(queue))
        queueUpdated(queue)
    }

    private fun queueTimeUpdated(queue: Queue) = event("queue_time_updated", queue.queueId, JsonPrimitive(queue.elapsed))

    private fun event(name: String, objectId: String, data: JsonElement) = emit(
        buildJsonObject {
            put("event", name)
            put("object_id", objectId)
            put("data", data)
        },
    )

    private fun playerJson(player: Speaker): JsonObject {
        val queue = queues.getValue(player.activeSource)
        val item = queue.current
        val state = if (player.available) queue.state else State.IDLE
        val active = player.available && item != null && state != State.IDLE
        return buildJsonObject {
            put("player_id", player.playerId)
            put("provider", player.provider)
            put("type", "player")
            put("name", player.name)
            put("display_name", player.name)
            put("available", player.available)
            putJsonObject("device_info") {
                put("model", "Dev Speaker")
                put("manufacturer", "CasaAmp Dev")
                put("software_version", "1.0.0")
                put("model_id", JsonNull)
                put("manufacturer_id", JsonNull)
                putJsonObject("identifiers") { put("uuid", player.playerId) }
                put("mac_address", JsonNull)
                put("ip_address", "127.0.0.1")
            }
            putJsonArray("supported_features") { player.features.forEach(::add) }
            put("playback_state", state.wire)
            put("state", state.wire)
            put("elapsed_time", if (active) JsonPrimitive(queue.elapsed) else JsonNull)
            put("elapsed_time_last_updated", if (active) JsonPrimitive(queue.lastUpdated) else JsonNull)
            put("powered", true)
            put("volume_level", player.volume)
            put("volume_muted", player.muted)
            putJsonArray("group_members") { player.groupMembers.forEach(::add) }
            putJsonArray("group_childs") { player.groupMembers.forEach(::add) }
            putJsonArray("static_group_members") {}
            putJsonArray("can_group_with") { player.canGroupWith.forEach(::add) }
            put("synced_to", player.syncedTo)
            put("active_sound_mode", JsonNull)
            putJsonArray("sound_mode_list") {}
            putJsonArray("options") {}
            put("active_source", player.activeSource)
            putJsonArray("source_list") {
                addJsonObject {
                    put("id", player.playerId)
                    put("name", "Music Assistant Queue")
                    put("passive", false)
                    put("can_play_pause", true)
                    put("can_seek", true)
                    put("can_next_previous", true)
                    put("can_shuffle", true)
                    put("can_repeat", true)
                    put("shuffle_enabled", JsonNull)
                    put("repeat_mode", JsonNull)
                    put("account_id", JsonNull)
                }
            }
            put("active_group", JsonNull)
            put("current_media", if (active) currentMediaJson(queue, item!!) else JsonNull)
            put("enabled", true)
            put("hide_in_ui", player.hideInUi)
            putJsonArray("hide_player_in_ui") {
                (if (player.hideInUi) listOf("always") else listOf("when_unavailable", "when_synced", "when_group_active"))
                    .forEach(::add)
            }
            put("private", player.private)
            put("expose_to_ha", !player.private)
            put("icon", "speaker")
            put("group_volume", groupVolume(player))
            put("group_volume_muted", JsonNull)
            putJsonObject("extra_attributes") {}
            putJsonObject("extra_data") {}
            put("power_control", "none")
            put("volume_control", "native")
            put("mute_control", "native")
            putJsonArray("output_protocols") {}
            put("active_output_protocol", JsonNull)
            put("needs_setup", false)
            put("setup_reason", JsonNull)
            put("has_setup_flow", false)
            put("sleep_timer_expires_at", JsonNull)
            put("active_source_audio", JsonNull)
        }
    }

    private fun groupVolume(player: Speaker): Int {
        val members = player.groupMembers.ifEmpty { listOf(player.playerId) }.map(speakers::getValue)
        return members.sumOf { it.volume } / members.size
    }

    private fun currentMediaJson(queue: Queue, item: Item) = buildJsonObject {
        val track = item.track
        put("uri", "$LIBRARY://track/${track.itemId}")
        put("media_type", "track")
        put("title", track.title)
        put("artist", track.artist.name)
        put("album", track.album.name)
        put("album_artist", track.artist.name)
        put("image_url", "$STREAM_SERVER/imageproxy/${track.proxyId}?size=512&fmt=jpeg")
        put("duration", track.duration)
        put("source_id", queue.queueId)
        put("queue_item_id", item.queueItemId)
        put("elapsed_time", queue.elapsed.toInt())
        put("elapsed_time_last_updated", queue.lastUpdated)
    }

    private fun queueJson(queue: Queue): JsonObject {
        val owner = speakers.getValue(queue.queueId)
        val current = queue.current
        val nextIndex = queue.currentIndex?.plus(1)
        val next = nextIndex?.let(queue.items::getOrNull)
        return buildJsonObject {
            put("queue_id", queue.queueId)
            put("active", owner.syncedTo == null && current != null)
            put("display_name", owner.name)
            put("available", owner.available)
            put("items", queue.items.size)
            put("shuffle_enabled", queue.shuffle)
            put("repeat_mode", queue.repeat)
            put("crossfade_enabled", false)
            put("autoplay_enabled", false)
            put("dont_stop_the_music_enabled", false)
            put("overlay_enabled", false)
            put("overlay_source", JsonNull)
            put("overlay_volume", 100)
            put("smart_fades_active", false)
            put("smart_shuffle_active", false)
            put("current_index", queue.currentIndex)
            put("index_in_buffer", if (queue.state == State.PLAYING) queue.currentIndex else null)
            put("ended", false)
            put("elapsed_time", queue.elapsed)
            put("elapsed_time_last_updated", queue.lastUpdated)
            put("playback_speed", 1.0)
            put("state", queue.state.wire)
            put("current_item", current?.let { itemJson(queue.queueId, it, queue.currentIndex!!) } ?: JsonNull)
            put("next_item", next?.let { itemJson(queue.queueId, it, nextIndex) } ?: JsonNull)
            putJsonArray("sources") {}
            put("flow_mode", false)
            put("resume_pos", 0)
            put("is_dynamic", false)
            putJsonObject("extra_attributes") {}
            putJsonArray("radio_source") {}
        }
    }

    private fun itemJson(queueId: String, item: Item, index: Int) = buildJsonObject {
        val track = item.track
        put("queue_id", queueId)
        put("queue_item_id", item.queueItemId)
        put("name", "${track.artist.name} - ${track.title}")
        put("duration", track.duration)
        put("sort_index", index)
        put("streamdetails", streamDetailsJson(track))
        put("media_item", trackJson(track))
        put("image", imageJson(track))
        put("index", index)
        put("available", true)
        putJsonObject("extra_attributes") {}
    }

    private fun streamDetailsJson(track: Track) = buildJsonObject {
        put("provider", LIBRARY)
        put("item_id", track.itemId)
        putJsonObject("audio_format") {
            put("content_type", track.format.contentType)
            put("codec_type", track.format.contentType)
            put("sample_rate", track.format.sampleRate)
            put("bit_depth", track.format.bitDepth)
            put("channels", 2)
            put("output_format_str", track.format.contentType)
            put("bit_rate", 0)
        }
        put("media_type", "track")
        put("stream_type", "custom")
        put("duration", track.duration)
        put("size", JsonNull)
        put("stream_metadata", JsonNull)
        put("loudness", JsonNull)
        put("loudness_album", JsonNull)
        put("prefer_album_loudness", false)
        put("target_loudness", JsonNull)
        put("stream_title", JsonNull)
    }

    private fun trackJson(track: Track) = buildJsonObject {
        put("item_id", track.itemId)
        put("provider", LIBRARY)
        put("name", track.title)
        put("version", "")
        put("sort_name", track.title.lowercase())
        put("uri", "$LIBRARY://track/${track.itemId}")
        putJsonArray("external_ids") {}
        put("is_playable", true)
        put("media_type", "track")
        putJsonArray("provider_mappings") {
            addJsonObject {
                put("item_id", track.itemId)
                put("provider_domain", "filesystem_local")
                put("provider_instance", "filesystem_local--dev")
                put("available", true)
                put("in_library", true)
                putJsonObject("audio_format") {
                    put("content_type", track.format.contentType)
                    put("sample_rate", track.format.sampleRate)
                    put("bit_depth", track.format.bitDepth)
                    put("channels", 2)
                    put("bit_rate", 0)
                }
            }
        }
        putJsonObject("metadata") { putJsonArray("images") { add(imageJson(track)) } }
        put("favorite", false)
        put("position", JsonNull)
        put("date_added", JsonNull)
        put("duration", track.duration)
        putJsonArray("artists") { add(mappingJson("artist", track.artist, null)) }
        put("last_played", 0)
        put("album", mappingJson("album", track.album, imageJson(track)))
        put("disc_number", 1)
        put("track_number", track.trackNumber)
    }

    private fun mappingJson(mediaType: String, named: Named, image: JsonObject?) = buildJsonObject {
        put("item_id", named.id)
        put("provider", LIBRARY)
        put("name", named.name)
        put("version", "")
        put("sort_name", named.name.lowercase())
        put("uri", "$LIBRARY://$mediaType/${named.id}")
        putJsonArray("external_ids") {}
        put("is_playable", true)
        put("media_type", mediaType)
        put("available", true)
        put("image", image ?: JsonNull)
        put("year", JsonNull)
    }

    private fun imageJson(track: Track) = buildJsonObject {
        put("type", "thumb")
        put("path", track.imagePath)
        put("provider", IMAGE_PROVIDER)
        put("remotely_accessible", false)
        put("proxy_id", track.proxyId)
    }

    companion object {
        const val LIVING_ROOM = "dev-living-room"
        const val KITCHEN = "dev-kitchen"
        const val BEDROOM = "dev-bedroom"
        const val OFFICE = "dev-office"
        const val GARAGE = "dev-garage"
        const val WEB_PLAYER = "dev-web-player"
    }
}
