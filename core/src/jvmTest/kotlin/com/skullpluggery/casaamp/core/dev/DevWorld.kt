package com.skullpluggery.casaamp.core.dev

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.roundToInt
import kotlin.random.Random

class DevError(val code: Int, details: String) : Exception(details)

private const val SPEAKERS_PROVIDER = "dev_speakers"
private const val WEB_PROVIDER = "dev_web"
private const val LIGHTS_PROVIDER = "dev_lights"

private val speakerFeatures = listOf("pause", "seek", "next_previous", "play_media", "set_members", "volume_set", "volume_mute")
private val webFeatures = speakerFeatures - "set_members"

internal enum class State(val wire: String) { IDLE("idle"), PAUSED("paused"), PLAYING("playing") }

/* A queue with fewer items left than this is filled up by Autoplay, as on the real server. */
private const val RUNNING_LOW = 5
private const val AUTOPLAY_BATCH = 5

/* The real server stops a queue that stays paused this long, and the position is kept. */
private const val PAUSE_SECONDS = 30

/* What is played in its own order, so with shuffle off. */
private val orderedTypes = listOf("album", "audiobook", "podcast", "podcast_episode")

/* From here on in a track, Previous starts it again. */
private const val RESTART_SECONDS = 5
private const val START_SECONDS = 1.0

internal class Item(val queueItemId: String, val media: Playable, var addedByAutoplay: Boolean = false) {
    var speed = 1.0

    /* Where a book was asked to start, over how far it is played. */
    var startsAt: Double? = null

    val begins: Double get() = startsAt ?: (media as? Spoken)?.resumesAt ?: 0.0

    /* Its place when nothing is shuffled, as the real server counts it. */
    var sortIndex = 0

    var partyGuest = false
    var partyBoosted = false

    /* The queue's crossfade when this item started, which it keeps. */
    var crossfades = true
}

internal class Speaker(
    val playerId: String,
    var defaultName: String,
    val provider: String = SPEAKERS_PROVIDER,
    val type: String = "player",
    val available: Boolean = true,
    val hideInUi: Boolean = false,
    val private: Boolean = false,
    val groupsWith: List<String> = emptyList(),
    val features: List<String> = speakerFeatures,
    val protocol: String? = null,
    var volume: Int,
) {
    var customName: String? = null
    val name: String get() = customName ?: defaultName

    /* The channels each of its outputs plays, under the key its settings have for it. A light has no output. */
    val channels: MutableMap<String, String> =
        (if ("play_media" in features) listOfNotNull(OUTPUT_CHANNELS, protocol?.let { "${protocolId(playerId)}||protocol||$OUTPUT_CHANNELS" }) else emptyList())
            .associateWithTo(mutableMapOf()) { "stereo" }
    var muted = false
    var groupMembers: List<String> = emptyList()
    var syncedTo: String? = null
    var sleepsAt: Double? = null
    var sleepsAtEnd = false
    var dsp: JsonObject = dspConfigJson
    val sleeps: Boolean get() = sleepsAtEnd || sleepsAt != null
    val activeSource: String get() = syncedTo ?: playerId
}

internal class Queue(val queueId: String, val items: MutableList<Item> = mutableListOf()) {
    val sources = mutableListOf<LibraryItem>()
    var currentIndex: Int? = null
    var state = State.IDLE
    var elapsed = 0.0
    var lastUpdated = 0.0

    /* After next or previous: when the item announced at once is really started. */
    var startsAt: Double? = null

    /* While the speaker fills its buffer: when it is to be heard. */
    var soundsAt: Double? = null

    /* When the next item began to sound, while the queue still names the last one. */
    var overAt: Double? = null

    /* When a listener paused it, for the server to stop it a while after. */
    var pausedAt: Double? = null

    /* Played to its end, where it stays on its last item until something is played. */
    var ended = false
    var shuffle = false
    var repeat = "off"
    var dynamic = false
    var normalisation = "global"
    var crossfade = true
    var ambientSound = false
    var autoplay = false
    val current: Item? get() = currentIndex?.let(items::getOrNull)

    /* In 2.11 repeat masks the choice. */
    fun autoplays(is210: Boolean) = autoplay && (is210 || repeat == "off")

    private val speed: Double get() = current?.speed ?: 1.0

    fun position(at: Double) = if (state == State.PLAYING && soundsAt == null) elapsed + (at - lastUpdated) * speed else elapsed

    fun endsAt(duration: Int) = lastUpdated + (duration - elapsed) / speed

    /* Everything from here on, the new items first, counts on from its own place, so a later end of shuffle knows the order. */
    fun insert(index: Int, listed: List<Item>, played: List<Item> = listed) {
        (listed + items.drop(index)).forEachIndexed { i, item -> item.sortIndex += index + i }
        items.addAll(index, played)
    }

    /* An audiobook or episode goes on from where it was left. */
    fun begin(index: Int, position: Double = items.getOrNull(index)?.begins ?: 0.0) {
        ended = false
        startsAt = null
        soundsAt = null
        overAt = null
        currentIndex = index
        elapsed = position
        current?.crossfades = crossfade
    }
}

class DevWorld(
    bigQueue: Boolean = false,
    bigLibrary: Boolean = false,
    noSpoken: Boolean = false,
    tidal: Boolean = false,
    private val is210: Boolean = true,
    private val bufferSeconds: Double = 0.0,
    private val now: () -> Double = { System.currentTimeMillis() / 1000.0 },
    private val emit: (JsonObject) -> Unit = {},
) {
    private val lock = Any()
    val library = DevLibrary(bigLibrary, is210, noSpoken, tidal)

    private val everySpeaker = listOf(
        Speaker(LIVING_ROOM, "Living Room", groupsWith = listOf(SPEAKERS_PROVIDER), protocol = "AirPlay", volume = 35),
        Speaker(KITCHEN, "Kitchen", groupsWith = listOf(LIVING_ROOM, BEDROOM), protocol = "Chromecast", volume = 20),
        Speaker(BEDROOM, "Bedroom", groupsWith = listOf(SPEAKERS_PROVIDER), protocol = "DLNA", volume = 15),
        Speaker(OFFICE, "Office", available = false, groupsWith = listOf(SPEAKERS_PROVIDER), volume = 40),
        Speaker(GARAGE, "Garage Subwoofer", hideInUi = true, volume = 50),
        Speaker(WEB_PLAYER, "Lobby Web Player", provider = WEB_PROVIDER, hideInUi = true, private = true, features = webFeatures, volume = 100),
        Speaker(SHOWN_WEB_PLAYER, "Study Web Player", provider = WEB_PROVIDER, private = true, features = webFeatures, volume = 60),
        Speaker(LIGHT, "Alcove Light", provider = LIGHTS_PROVIDER, type = "light", features = listOf("set_members"), volume = 100),
    ).associateBy { it.playerId }

    private val everyQueue = everySpeaker.keys.associateWith { Queue(it) }
    private val removed = mutableSetOf<String>()
    private val disabled = mutableSetOf<String>()
    private val speakers get() = everySpeaker - removed - disabled
    private val queues get() = everyQueue - removed - disabled

    init {
        val started = now()
        queues.getValue(LIVING_ROOM).apply {
            insert(0, library.tracks.take(14).map(::newItem))
            sources += library.tracks.first().album
            currentIndex = 3
            state = State.PLAYING
            lastUpdated = started
        }
        queues.getValue(BEDROOM).apply {
            insert(0, library.tracks.subList(14, 20).map(::newItem))
            currentIndex = 1
            state = State.PAUSED
            elapsed = 12.0
            lastUpdated = started
            ambientSound = true
            items[1].speed = 1.25
            autoplay = true
            items.takeLast(2).forEach { it.addedByAutoplay = true }
        }
        if (bigQueue) {
            queues.getValue(KITCHEN).apply {
                insert(0, library.bigPlaylist.tracks.take(1_200).map(::newItem))
                currentIndex = 640
                lastUpdated = started
            }
        }
    }

    /* As guests of the Party plugin leave a queue that plays: what one of them boosted comes next, then what they added. */
    internal fun guestsAdded() = synchronized(lock) {
        val queue = queues.getValue(LIVING_ROOM)
        queue.items.drop(queue.currentIndex!! + 1).take(3).forEachIndexed { place, item ->
            item.partyGuest = true
            item.partyBoosted = place == 0
        }
    }

    /* The queue the Party plugin picks by itself: one that plays, else a paused one, else any. */
    internal fun partyQueue(): String? = synchronized(lock) {
        val usable = queues.values.filter { speakers.getValue(it.queueId).available }
        (usable.firstOrNull { it.state == State.PLAYING } ?: usable.firstOrNull { it.state == State.PAUSED } ?: usable.firstOrNull())?.queueId
    }

    private fun newItem(media: Playable) = Item(UUID.randomUUID().toString().replace("-", ""), media)

    fun hasImage(proxyId: String): Boolean = library.hasImage(proxyId)

    internal fun cover(proxyId: String): Cover = library.cover(proxyId)

    /* As the real server: a play that starts now settles the queue's shuffle, where `shuffle` wins and an album keeps
       its own order without it; a shuffled play starts anywhere, or at the chosen item. What comes before the chosen
       item of an album or playlist is left out, unless the play is shuffled, where it joins the rest. */
    fun playMedia(queueId: String, media: JsonElement, option: String?, startItem: String?, shuffle: Boolean? = null) = synchronized(lock) {
        val queue = controllable(queueId)
        val uris = mediaUris(media)
        val resolved = uris.map { it to library.resolve(it) }
        val startsNow = option == null || option == "play" || option == "replace"
        val endless = uris.any { it.startsWith(ENDLESS_MIX) }
        val keepsShuffle = queue.shuffle && !queue.dynamic && orderedTypes.none { "://$it/" in uris.firstOrNull().orEmpty() }
        val shuffles = if (startsNow) endless || shuffle ?: keepsShuffle else queue.shuffle
        val listed = resolved.flatMap { (uri, items) -> when {
            "://podcast/" in uri -> podcastFrom(items, startItem)
            startItem != null && startsInside(uri) -> from(items, startItem, keepsBefore = shuffles)
            else -> items
        } }
        val chapter = startItem?.let { (listed.firstOrNull() as? Audiobook)?.startOfChapter(it) }
        if (listed.isEmpty()) throw DevError(2, "No playable items found")
        if (startsNow) {
            left(queue)
            queue.dynamic = endless
            queue.shuffle = shuffles
            if (queue.dynamic) queue.repeat = "off"
        }
        val items = listed.map { newItem(library.asPlayed(it)) }
        items.first().startsAt = chapter
        val played = when {
            !startsNow || !shuffles -> items
            startItem == null -> items.shuffled(Random(items.size))
            else -> items.take(1) + items.drop(1).shuffled(Random(items.size))
        }
        val wentOnFromEnd = queue.ended && option == "add"
        if (queue.ended && option != "add") {
            queue.items.clear()
            queue.currentIndex = null
            queue.ended = false
        }
        if (option != "add" && option != "next") queue.sources.clear()
        queue.sources += uris.mapNotNull(library::sourceOf).filter { added -> queue.sources.none { it.uri == added.uri } }
        val afterCurrent = (queue.currentIndex ?: -1) + 1
        when (option ?: "play") {
            "play" -> {
                queue.insert(afterCurrent, items, played)
                loadAndStart(queue, afterCurrent)
            }
            "replace" -> {
                queue.items.clear()
                queue.insert(0, items, played)
                loadAndStart(queue, 0)
            }
            "next" -> {
                queue.insert(afterCurrent, items)
                staged(queue)
            }
            "replace_next" -> {
                queue.items.subList(afterCurrent, queue.items.size).clear()
                queue.insert(afterCurrent, items)
                staged(queue)
            }
            "add" -> {
                val autoplayed = queue.items.withIndex().firstOrNull { (i, item) -> i >= afterCurrent && item.addedByAutoplay }?.index
                queue.insert(autoplayed ?: queue.items.size, items)
                if (wentOnFromEnd) queue.begin(afterCurrent)
                staged(queue)
            }
            else -> throw DevError(3, "Invalid option: $option")
        }
    }

    /* Music that waits in a queue that had none makes its first item the current one. */
    private fun staged(queue: Queue) {
        if (queue.currentIndex == null) queue.begin(0)
        queueItemsUpdated(queue)
    }

    /* As the real server: from the chosen episode on to the newest, or else from the oldest that is not played. */
    private fun podcastFrom(episodes: List<Playable>, startItem: String?): List<Playable> {
        val first = if (startItem == null) {
            episodes.firstOrNull { (it as Episode).fullyPlayed != true } ?: episodes.firstOrNull()
        } else {
            episodes.firstOrNull { it.itemId == startItem || it.uri == startItem }
        } ?: throw DevError(3, "Unable to resolve episode to play")
        return episodes.dropWhile { it !== first }
    }

    private fun Audiobook.startOfChapter(number: String): Double {
        val position = number.toIntOrNull() ?: throw DevError(999, "invalid literal for int(): $number")
        return startOf((chapters.getOrNull(position - 1) ?: throw DevError(3, "Unable to resolve chapter to play for Audiobook $name")).start)
    }

    /* What is left of a book or an episode, so that it goes on from there. */
    private fun left(queue: Queue, stillOn: Boolean = false) {
        val item = queue.current ?: return
        if (queue.state == State.IDLE) return
        val position = queue.position(now()).toInt()
        (item.media as? Spoken)?.played(position, stillOn)
        if (!stillOn) heard(item.media, position)
        item.startsAt = null
    }

    /* As the real server, which leaves out what was on for less than five seconds. */
    private fun heard(media: Playable, position: Int) {
        if (position < 5 && media !is Spoken) return
        library.heard(media)
        event(
            "playlog_updated",
            media.uri,
            buildJsonObject {
                put("uri", media.uri)
                put("media_type", media.mediaType)
                put("fully_played", if (media is Spoken) media.fullyPlayed == true else position >= (media.duration ?: Int.MAX_VALUE) * 0.9)
                put("seconds_played", if (media is Spoken) media.playedSeconds ?: 0 else position)
                put("userid", JsonNull)
            },
        )
    }

    private fun startsInside(uri: String) = !uri.startsWith(ENDLESS_MIX) && ("://album/" in uri || "://playlist/" in uri)

    private fun from(items: List<Playable>, startItem: String, keepsBefore: Boolean): List<Playable> {
        val before = items.takeWhile { it.itemId != startItem && it.uri != startItem }
        if (before.size == items.size) return emptyList()
        return items.drop(before.size) + if (keepsBefore) before else emptyList()
    }

    /* What the deprecated `radio_mode` stands for. */
    fun asMixes(media: JsonElement) = JsonArray(mediaUris(media).map { JsonPrimitive(if (it.startsWith(ENDLESS_MIX)) it else ENDLESS_MIX + it) })

    private fun loadAndStart(queue: Queue, index: Int) {
        release(queue)
        queue.begin(index)
        starting(queue) { queueItemsUpdated(queue) }
    }

    /* As the real server while it holds a play action: it tells of the item where it will start, with
       `play_action_in_progress`, and once the speaker plays of the position the speaker reports. */
    private fun starting(queue: Queue, tell: () -> Unit = { queueUpdated(queue) }) {
        queue.lastUpdated = now()
        queue.state = State.PLAYING
        queue.soundsAt = queue.lastUpdated + bufferSeconds
        tell()
        if (bufferSeconds == 0.0) sounds(queue, queue.lastUpdated) else playersOf(queue).forEach(::playerUpdated)
    }

    private fun sounds(queue: Queue, at: Double) {
        queue.lastUpdated = queue.soundsAt!!
        queue.soundsAt = null
        queue.elapsed = queue.position(at)
        queue.lastUpdated = at
        queueUpdated(queue)
        queueTimeUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    private fun mediaUris(media: JsonElement): List<String> = when (media) {
        is JsonArray -> media.flatMap(::mediaUris)
        is JsonObject -> listOfNotNull((media["uri"] as? JsonPrimitive)?.content)
        is JsonPrimitive -> listOf(media.content)
    }

    fun players(returnUnavailable: Boolean = true): JsonArray = synchronized(lock) {
        JsonArray(speakers.values.filter { returnUnavailable || it.available }.map(::playerJson))
    }

    /* What plays, or what a station says it plays. */
    internal fun playingTrack(playerId: String): Track? = synchronized(lock) {
        when (val media = queues.getValue(usable(playerId).activeSource).current?.media) {
            is Track -> media
            is Radio -> media.song?.track
            else -> null
        }
    }

    fun queues(): JsonArray = synchronized(lock) { JsonArray(queues.values.map(::queueJson)) }

    fun items(queueId: String, limit: Int, offset: Int): JsonArray = synchronized(lock) {
        val queue = queues[queueId] ?: return@synchronized JsonArray(emptyList())
        val playing = outputPlayerIds(speakers.getValue(queueId))
        val processing = processingOf(queue)
        JsonArray(
            queue.items.withIndex().drop(offset.coerceAtLeast(0)).take(limit.coerceAtLeast(0))
                .map { (index, item) -> itemJson(queue.queueId, item, index, playing.takeIf { index == queue.currentIndex && queue.state != State.IDLE }, processing, is210) },
        )
    }

    /* The real server hears from the speaker that a track began and passes its position on at once, but looks at what plays
       only `naming` seconds later: until then the position stands by the track before. */
    fun tick(naming: Double = 0.0) = synchronized(lock) {
        val at = now()
        queues.values.filter { queue -> queue.startsAt?.let { it <= at } == true }.forEach { startAt(it, it.currentIndex!!) }
        queues.values.filter { queue -> queue.soundsAt?.let { it <= at } == true }.forEach { sounds(it, at) }
        speakers.values.filter { it.sleeps }.forEach { player ->
            val queue = queues.getValue(player.playerId)
            val ended = queue.state == State.PLAYING && queue.position(at) >= (queue.current?.media?.duration ?: Int.MAX_VALUE)
            if (if (player.sleepsAtEnd) ended else player.sleepsAt!! <= at) {
                setSleep(player, at = null, atEnd = false)
                stop(queues.getValue(player.activeSource))
            }
        }
        queues.values.filter { it.state == State.PLAYING }.forEach { queue -> if (named(queue, at, naming)) advanceFinished(queue, at) }
        queues.values.filter { it.state == State.PAUSED && (it.pausedAt ?: at) + PAUSE_SECONDS <= at }.forEach(::stop)
    }

    private fun named(queue: Queue, at: Double, naming: Double): Boolean {
        val duration = queue.current?.media?.duration ?: return true
        if (naming == 0.0 || queue.position(at) < duration || queue.repeat != "one" && queue.currentIndex == queue.items.lastIndex) return true
        if (queue.overAt == null) {
            queue.overAt = at
            event("queue_time_updated", queue.queueId, JsonPrimitive(queue.position(at) - duration))
        }
        return at >= queue.overAt!! + naming
    }

    private fun advanceFinished(queue: Queue, at: Double) {
        var changed = false
        while (queue.state == State.PLAYING) {
            val duration = queue.current?.media?.duration ?: break
            if (queue.position(at) < duration) break
            val endedAt = queue.endsAt(duration)
            val index = queue.currentIndex!!
            queue.current?.media?.let { media ->
                (media as? Spoken)?.played(duration, stillOn = false)
                heard(media, duration)
            }
            val next = when {
                queue.repeat == "one" -> index
                index + 1 < queue.items.size -> index + 1
                queue.repeat == "all" -> 0
                else -> null
            }
            if (next == null) {
                queue.state = State.IDLE
                queue.elapsed = 0.0
                queue.ended = true
            } else {
                queue.begin(next)
            }
            queue.lastUpdated = endedAt
            changed = true
        }
        if (changed) {
            queue.elapsed = queue.position(at)
            queue.lastUpdated = at
            fillAutoplay(queue)
            queueUpdated(queue)
            queueTimeUpdated(queue)
            playersOf(queue).forEach(::playerUpdated)
        }
    }

    /* As the real server: these commands go to the leader of a speaker that plays along, while a timer set before it
       joined stays on it and then stops its leader. `mode` is from 2.11. */
    fun sleepTimerSet(playerId: String, seconds: Int?, mode: String?): JsonElement = synchronized(lock) {
        val player = speakers.getValue(usable(playerId).activeSource)
        val atEnd = mode == "end_of_item" && !is210
        if (is210 && seconds == null) throw DevError(999, "`seconds` is required.")
        val queue = queues.getValue(player.playerId)
        if (atEnd && (queue.state == State.IDLE || queue.current?.media?.duration == null)) throw DevError(3, "Sleep timer mode $mode needs a playing item with a known duration")
        if (!atEnd && (seconds == null || seconds <= 0)) throw DevError(3, "Sleep timer duration must be greater than zero seconds")
        setSleep(player, at = if (atEnd) null else now() + seconds!!, atEnd)
        sleepExpiry(player, queues.getValue(player.playerId))
    }

    fun sleepTimerGet(playerId: String): JsonElement = synchronized(lock) {
        val player = speakers.getValue(usable(playerId).activeSource)
        sleepExpiry(player, queues.getValue(player.playerId))
    }

    fun sleepTimerClear(playerId: String) = synchronized(lock) {
        setSleep(speakers.getValue(usable(playerId).activeSource), at = null, atEnd = false)
    }

    private fun setSleep(player: Speaker, at: Double?, atEnd: Boolean) {
        player.sleepsAt = at
        player.sleepsAtEnd = atEnd
        playerUpdated(player)
        event("player_sleep_timer_updated", player.playerId, sleepExpiry(player, queues.getValue(player.playerId)))
    }

    /* As the real server: the speaker tells of it first, and its queue follows. */
    private fun stop(queue: Queue) {
        if (queue.state == State.IDLE) return
        settled(queue)
        queue.startsAt = null
        queue.soundsAt = null
        queue.state = State.IDLE
        playersOf(queue).forEach(::playerUpdated)
        queueUpdated(queue)
    }

    fun queuePlayPause(queueId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        if (queue.state == State.PLAYING) pause(queue) else play(queue)
    }

    fun queuePause(queueId: String) = synchronized(lock) {
        val queue = queues[queueId] ?: return@synchronized
        usable(queueId)
        if (queue.state == State.PLAYING) pause(queue)
    }

    /* While it plays, the real server starts the item again at the same position. */
    fun queueResume(queueId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        if (queue.items.isEmpty()) throw DevError(8, "Queue is empty")
        if (queue.ended) startAt(queue, 0) else startAt(queue, queue.currentIndex ?: 0, queue.position(now()))
    }

    /* The real server answers that it went well where there is nothing to go to. */
    fun queueNext(queueId: String) = synchronized(lock) {
        val queue = active(queueId)
        val index = queue.currentIndex ?: return@synchronized
        when {
            index + 1 < queue.items.size -> announce(queue, index + 1)
            queue.repeat == "all" -> announce(queue, 0)
        }
    }

    fun queuePrevious(queueId: String) = synchronized(lock) {
        val queue = active(queueId)
        val index = queue.currentIndex ?: return@synchronized
        announce(queue, if (queue.position(now()) < RESTART_SECONDS) (index - 1).coerceAtLeast(0) else index)
    }

    fun queuePlayIndex(queueId: String, index: JsonPrimitive, seekPosition: Int?) = synchronized(lock) {
        val queue = controllable(queueId)
        val position = indexOf(queue, index) ?: throw DevError(3, "Item $index not found in queue")
        startAt(queue, position, seekPosition?.toDouble())
    }

    fun queueSkip(queueId: String, seconds: Int) = synchronized(lock) {
        val queue = active(queueId)
        seekTo(queue, (queue.position(now()) + seconds).toInt())
    }

    fun queueSeek(queueId: String, position: Int) = synchronized(lock) { seekTo(active(queueId), position) }

    fun queueShuffle(queueId: String, enabled: Boolean) = synchronized(lock) {
        val queue = controllable(queueId)
        if (enabled == queue.shuffle) return@synchronized
        if (queue.dynamic) throw DevError(12, "Cannot change shuffle while the queue is in dynamic mode")
        queue.shuffle = enabled
        val upcoming = (queue.currentIndex ?: -1) + 1
        val tail = queue.items.drop(upcoming)
        val ordered = if (enabled) tail else tail.sortedBy { it.sortIndex }
        queue.items.subList(upcoming, queue.items.size).clear()
        queue.insert(upcoming, ordered, if (enabled) ordered.shuffled(Random(queue.items.size)) else ordered)
        queueItemsUpdated(queue)
    }

    fun queueRepeat(queueId: String, mode: String) = synchronized(lock) {
        val queue = controllable(queueId)
        if (mode !in setOf("off", "one", "all")) throw DevError(3, "Invalid repeat mode: $mode")
        if (mode == queue.repeat) return@synchronized
        if (queue.dynamic) throw DevError(12, "Cannot change repeat while the queue is in dynamic mode")
        queue.repeat = mode
        queueUpdated(queue)
    }

    /* From 2.11 refused while the queue repeats, and turning it off takes out what it added that is still to play. */
    fun queueAutoplay(queueId: String, enabled: Boolean) = synchronized(lock) {
        val queue = controllable(queueId)
        if (!is210 && enabled && queue.repeat != "off") throw DevError(12, "Cannot enable autoplay while repeat is on")
        queue.autoplay = enabled
        if (enabled) {
            fillAutoplay(queue)
        } else if (!is210) {
            val upcoming = queue.items.drop((queue.currentIndex ?: -1) + 1).filter { it.addedByAutoplay }.toSet()
            if (queue.items.removeAll(upcoming)) queueItemsUpdated(queue)
        }
        queueUpdated(queue)
    }

    private fun fillAutoplay(queue: Queue) {
        val index = queue.currentIndex ?: return
        if (!queue.autoplays(is210) || queue.dynamic || queue.items.last().media is Radio || queue.items.size - index >= RUNNING_LOW) return
        queue.insert(queue.items.size, library.tracks.shuffled(Random(queue.items.size)).take(AUTOPLAY_BATCH).map { newItem(it).apply { addedByAutoplay = true } })
        queueItemsUpdated(queue)
    }

    /* As the real server, the track that plays keeps the crossfade it started with; the queue says at once. */
    fun queueCrossfade(queueId: String, enabled: Boolean) = synchronized(lock) {
        val queue = controllable(queueId)
        queue.crossfade = enabled
        queueUpdated(queue)
    }

    /* The real server takes another speed only for audiobooks and podcast episodes, not for tracks as here. */
    fun queueSpeed(queueId: String, speed: Double) = synchronized(lock) {
        val queue = controllable(queueId)
        if (speed !in 0.5..3.0) throw DevError(3, "Playback speed must be between 0.5 and 3.0, got $speed")
        val item = queue.current ?: throw DevError(8, "Cannot set playback speed: queue is empty")
        settled(queue)
        item.speed = speed
        queueUpdated(queue)
    }

    fun queueAmbientSound(queueId: String, enabled: Boolean) = synchronized(lock) {
        val queue = controllable(queueId)
        queue.ambientSound = enabled
        queueUpdated(queue)
    }

    /* Nothing plays here, so what restarts the music on the real server only shows the new state. */
    fun queueConfigSave(queueId: String, values: JsonObject) = synchronized(lock) {
        val queue = controllable(queueId)
        (values["volume_normalization"] as? JsonPrimitive)?.let { queue.normalisation = it.content }
        queueUpdated(queue)
    }

    fun queueConfig(queueId: String): JsonObject = synchronized(lock) { queueConfigJson(queueId, controllable(queueId).normalisation) }

    fun coreConfig(domain: String): JsonObject = synchronized(lock) {
        if (domain != "player_queues") throw DevError(999, "No config here for $domain")
        coreQueuesConfigJson(crossfadeSeconds)
    }

    fun coreConfigSave(domain: String, values: JsonObject): JsonObject = synchronized(lock) {
        (values["crossfade_duration"] as? JsonPrimitive)?.let {
            crossfadeSeconds = it.intOrNull?.takeIf { seconds -> seconds in 1..15 } ?: throw DevError(3, "crossfade_duration must be between 1 and 15")
        }
        coreConfig(domain)
    }

    private var crossfadeSeconds = 8

    fun dspConfig(playerId: String): JsonObject = synchronized(lock) { usable(playerId).dsp }

    fun dspConfigSave(playerId: String, config: JsonObject): JsonObject = synchronized(lock) {
        val player = usable(playerId)
        player.dsp = config
        event("player_dsp_config_updated", playerId, config)
        queueUpdated(queues.getValue(player.activeSource))
        config
    }

    private fun settled(queue: Queue) {
        val at = now()
        left(queue, stillOn = true)
        queue.elapsed = queue.position(at)
        queue.lastUpdated = at
    }

    fun queueMoveItem(queueId: String, queueItemId: String, shift: Int) = synchronized(lock) {
        val queue = controllable(queueId)
        val from = queue.items.indexOfFirst { it.queueItemId == queueItemId }
        if (from < 0) throw DevError(3, "Item $queueItemId not found in queue")
        val firstUpcoming = (queue.currentIndex ?: -1) + 1
        if (from < firstUpcoming) throw DevError(999, "Cannot move an item that is already played or buffered")
        val to = if (shift == 0) firstUpcoming else from + shift
        if (to !in firstUpcoming..queue.items.size) return@synchronized
        queue.items.add(minOf(to, queue.items.size - 1), queue.items.removeAt(from).apply { addedByAutoplay = false })
        queueItemsUpdated(queue)
    }

    /* From 2.11 the end is in front of what Autoplay added. */
    fun queueMoveItemEnd(queueId: String, queueItemId: String) = synchronized(lock) {
        val queue = controllable(queueId)
        val from = queue.items.indexOfFirst { it.queueItemId == queueItemId }
        if (from < 0) throw DevError(3, "Item $queueItemId not found in queue")
        val firstUpcoming = (queue.currentIndex ?: -1) + 1
        if (from < firstUpcoming) throw DevError(999, "Cannot move an item that is already played or buffered")
        val moved = queue.items.removeAt(from)
        val autoplayAt = (firstUpcoming until queue.items.size).firstOrNull { !is210 && queue.items[it].addedByAutoplay }
        queue.items.add(autoplayAt ?: queue.items.size, moved.apply { addedByAutoplay = false })
        queueItemsUpdated(queue)
    }

    fun queueDeleteItem(queueId: String, itemIdOrIndex: JsonPrimitive) = synchronized(lock) {
        val queue = controllable(queueId)
        val index = indexOf(queue, itemIdOrIndex) ?: throw DevError(if (itemIdOrIndex.isString) 3 else 999, "Item $itemIdOrIndex not found in queue")
        if (index <= (queue.currentIndex ?: -1)) if (is210) return@synchronized else throw DevError(12, "An item that was already played or is playing can not be removed")
        queue.items.removeAt(index)
        queueItemsUpdated(queue)
    }

    /* As the real server, which refuses a queue with nothing a playlist can hold. */
    fun queueSave(queueId: String, name: String) = synchronized(lock) {
        val uris = controllable(queueId).items.map { it.media }.filterIsInstance<Track>().map { it.uri }
        if (uris.isEmpty()) throw DevError(3, "No valid items in queue to save as playlist.")
        library.addToPlaylist(library.createPlaylist(name), uris)
    }

    fun queueClear(queueId: String) = synchronized(lock) { clear(controllable(queueId)) }

    fun queueTransfer(sourceQueueId: String, targetQueueId: String, autoPlay: Boolean?) = synchronized(lock) {
        val source = controllable(sourceQueueId)
        val target = controllable(targetQueueId)
        if (source === target) return@synchronized
        if (!is210 && source.items.isEmpty()) throw DevError(8, "Queue is empty")
        val playing = autoPlay ?: (source.state == State.PLAYING)
        val at = now()
        target.items.clear()
        target.items += source.items
        target.sources.clear()
        target.sources += source.sources
        target.currentIndex = source.currentIndex
        target.elapsed = source.position(at)
        target.lastUpdated = at
        target.pausedAt = null
        target.ended = source.ended
        target.shuffle = source.shuffle
        target.dynamic = source.dynamic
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

    /* Like the real server, a speaker that cannot join is left out with only a warning in the server's log, so the
       command still succeeds; a speaker that plays along elsewhere leaves that group first. */
    fun setMembers(targetId: String, add: List<String>, remove: List<String>) = synchronized(lock) {
        val target = usable(targetId)
        if ("set_members" !in target.features) throw DevError(9, "Player ${target.name} does not support group commands")
        if (targetId in remove && groupOf(target).isNotEmpty()) return@synchronized leaveOwnGroup(target, remove)
        val before = speakers.values.associateWith(::canGroupWith)
        val touched = linkedSetOf(target)
        target.syncedTo?.let { touched += leave(speakers.getValue(it), target) }
        val joining = canGroupWith(target)
        add.filter { it in joining }.map(speakers::getValue).filter { it.syncedTo != targetId }.forEach { child ->
            child.syncedTo?.let { touched += leave(speakers.getValue(it), child) }
            speakers.values.filter { it.syncedTo == child.playerId }.forEach { touched += leave(child, it) }
            stop(queues.getValue(child.playerId))
            child.syncedTo = targetId
            touched += child
        }
        remove.mapNotNull(speakers::get).filter { it.syncedTo == targetId }.forEach { touched += leave(target, it) }
        target.groupMembers = groupOf(target)
        val regrouped = speakers.values.filter { canGroupWith(it) != before.getValue(it) }
        (touched + regrouped).forEach(::playerUpdated)
    }

    /* As the real server: a group that plays or is paused goes on under the first of the others, with the queue; any other is
       dissolved. */
    private fun leaveOwnGroup(leader: Speaker, removed: List<String>) {
        val members = groupOf(leader) - leader.playerId
        val heirs = members.filter { it !in removed && speakers.getValue(it).available }
        val state = queues.getValue(leader.playerId).state
        members.forEach { leave(leader, speakers.getValue(it)) }
        if (heirs.isNotEmpty() && state != State.IDLE) {
            queueTransfer(leader.playerId, heirs.first(), autoPlay = state == State.PLAYING)
            heirs.drop(1).forEach { speakers.getValue(it).syncedTo = heirs.first() }
            speakers.getValue(heirs.first()).let { it.groupMembers = groupOf(it) }
        }
        (members + leader.playerId).forEach { playerUpdated(speakers.getValue(it)) }
    }

    fun volumeSet(playerId: String, level: Int) = synchronized(lock) {
        val player = reached(playerId) ?: return@synchronized
        if ("volume_set" !in player.features) throw DevError(9, "Player ${player.name} does not support volume")
        player.volume = level.coerceIn(0, 100)
        playerUpdated(player)
        player.syncedTo?.let { playerUpdated(speakers.getValue(it)) }
    }

    fun volumeStep(playerId: String, direction: Int) = synchronized(lock) {
        val player = reached(playerId) ?: return@synchronized
        volumeSet(playerId, player.volume + direction * stepAt(player.volume))
    }

    private fun stepAt(level: Int) = when (level) {
        in 0..9, in 91..100 -> 1
        in 10..29, in 71..90 -> 2
        else -> 3
    }

    /* As the real server: every member moves towards 100 or 0 by the same part of its way, so the balance stays. It goes
       by the levels of the first of a run of changes; here each counts from the last. */
    fun groupVolumeStep(playerId: String, direction: Int) = synchronized(lock) {
        val leader = speakers.getValue((reached(playerId) ?: return@synchronized).activeSource)
        val level = groupVolume(leader)
        groupVolumeSet(leader.playerId, level + direction * stepAt(level))
    }

    private fun groupVolumeSet(playerId: String, level: Int) {
        val leader = speakers.getValue(usable(playerId).activeSource)
        val members = leader.groupMembers.ifEmpty { listOf(leader.playerId) }.map(speakers::getValue)
        val loudest = members.maxOf { it.volume }
        val target = level.coerceIn(0, 100)
        members.forEach {
            it.volume = when {
                target >= loudest && loudest < 100 -> it.volume + ((100 - it.volume) * (target - loudest) / (100.0 - loudest)).roundToInt()
                target < loudest -> (it.volume * target / loudest.toDouble()).roundToInt()
                else -> it.volume
            }
        }
        members.forEach(::playerUpdated)
    }

    fun volumeMute(playerId: String, muted: Boolean) = synchronized(lock) {
        val player = reached(playerId) ?: return@synchronized
        if ("volume_mute" !in player.features) throw DevError(9, "Player ${player.name} does not support mute")
        player.muted = muted
        playerUpdated(player)
    }

    fun groupVolumeMute(playerId: String, muted: Boolean) = synchronized(lock) {
        val leader = speakers.getValue((reached(playerId) ?: return@synchronized).activeSource)
        leader.groupMembers.ifEmpty { listOf(leader.playerId) }.map(speakers::getValue).filter { "volume_mute" in it.features }.forEach {
            it.muted = muted
            playerUpdated(it)
        }
    }

    fun playerPlayPause(playerId: String) = synchronized(lock) {
        val queue = controllable(usable(playerId).activeSource)
        if (queue.state == State.PLAYING) pause(queue) else play(queue)
    }

    fun playerPlay(playerId: String) = synchronized(lock) {
        val queue = reached(playerId)?.let { queues.getValue(it.activeSource) } ?: return@synchronized
        if (queue.state != State.PLAYING) play(queue)
    }

    fun playerPause(playerId: String) = synchronized(lock) {
        val queue = reached(playerId)?.let { queues.getValue(it.activeSource) } ?: return@synchronized
        if (queue.state == State.PLAYING) pause(queue)
    }

    /* A member's stop goes to its leader. From 2.11 it ends the sleep timer as well. */
    fun playerStop(playerId: String) = synchronized(lock) {
        val queue = reached(playerId)?.let { queues.getValue(it.activeSource) } ?: return@synchronized
        speakers.getValue(queue.queueId).takeIf { !is210 && it.sleeps }?.let { setSleep(it, at = null, atEnd = false) }
        stop(queue)
    }

    /* A speaker someone deletes from the server, with its settings and its queue. */
    fun removePlayer(playerId: String) = synchronized(lock) {
        val player = usable(playerId)
        val touched = unregister(player)
        clear(queues.getValue(playerId))
        removed += playerId
        event("player_removed", playerId, JsonNull)
        touched.forEach(::playerUpdated)
    }

    /* A speaker turned off in its settings: gone from the lists too, but told as unavailable. */
    fun disablePlayer(playerId: String) = synchronized(lock) {
        val player = usable(playerId)
        val touched = unregister(player)
        stop(queues.getValue(playerId))
        val gone = JsonObject(playerJson(player) + ("available" to JsonPrimitive(false)))
        disabled += playerId
        event("player_updated", playerId, gone)
        touched.forEach(::playerUpdated)
    }

    fun addPlayer(playerId: String) = synchronized(lock) {
        removed -= playerId
        disabled -= playerId
        event("player_added", playerId, playerJson(speakers.getValue(playerId)))
        event("queue_added", playerId, queueJson(queues.getValue(playerId)))
    }

    /* Every speaker this one was grouped with, which plays on without it. */
    private fun unregister(player: Speaker): List<Speaker> {
        val leader = player.syncedTo?.let(speakers::getValue)
        val members = speakers.values.filter { it.syncedTo == player.playerId }
        leader?.let { leave(it, player) }
        members.forEach { leave(player, it) }
        return listOfNotNull(leader) + members
    }

    /* Also of a speaker that is turned off, which only this tells. */
    fun playerConfig(playerId: String): JsonObject = synchronized(lock) {
        val player = everySpeaker[playerId]?.takeIf { playerId !in removed } ?: throw DevError(999, "No config found for player id $playerId")
        playerConfigJson(player, enabled = playerId !in disabled)
    }

    /* A speaker that connects again under another name. The real server shows it unless the settings hold a name. */
    fun registerAs(playerId: String, name: String) = synchronized(lock) {
        val player = usable(playerId)
        val shown = player.name
        player.defaultName = name
        if (player.name != shown) playerUpdated(player)
    }

    /* As the real server: a setting it does not know is ignored, an empty name brings the speaker's own back, and what
       is the same already is told to nobody. The settings of an output are a config of their own, which 2.10 tells of
       under the output's id. Nothing plays here, so other channels do not start the music again. */
    fun playerConfigSave(playerId: String, values: JsonObject): JsonObject = synchronized(lock) {
        val player = everySpeaker[playerId]?.takeIf { playerId !in removed } ?: throw DevError(999, "No config found for player id $playerId")
        val name = if ("name" in values) (values["name"] as? JsonPrimitive)?.contentOrNull?.ifEmpty { null } else player.customName
        val renamed = name != player.customName
        val shown = player.name
        player.customName = name
        val changed = player.channels.keys.filter { key ->
            val value = (values[key] as? JsonPrimitive)?.contentOrNull ?: return@filter false
            player.channels.put(key, value) != value
        }
        val config = playerConfig(playerId)
        if (player.name != shown && playerId !in disabled) playerUpdated(player)
        val (ofOutputs, own) = changed.partition { it != OUTPUT_CHANNELS }
        val told = if (is210) {
            ofOutputs.map { it.substringBefore("||") } + listOfNotNull(playerId.takeIf { renamed || own.isNotEmpty() })
        } else {
            listOfNotNull(playerId.takeIf { renamed || changed.isNotEmpty() })
        }
        told.forEach { event("player_config_updated", it, config) }
        config
    }

    private fun leave(leader: Speaker, child: Speaker): List<Speaker> {
        child.syncedTo = null
        leader.groupMembers = groupOf(leader)
        return listOf(leader, child)
    }

    private fun groupOf(leader: Speaker): List<String> {
        val members = speakers.values.filter { it.syncedTo == leader.playerId }.map { it.playerId }
        return if (members.isEmpty()) emptyList() else listOf(leader.playerId) + members
    }

    /* The real server names whole players here, never a provider, and none at all for a speaker that plays along
       with another; it leaves out the leader of a group that is playing or paused. */
    private fun canGroupWith(player: Speaker): List<String> =
        if (player.syncedTo != null) {
            emptyList()
        } else {
            speakers.values
                .filter { it !== player && it.available && (it.playerId in player.groupsWith || it.provider in player.groupsWith) }
                .filterNot { it.groupMembers.isNotEmpty() && queues.getValue(it.playerId).state != State.IDLE }
                .map { it.playerId }
        }

    private fun usable(playerId: String): Speaker {
        val player = speakers[playerId] ?: throw DevError(10, "Player $playerId is not available")
        if (!player.available) throw DevError(10, "Player ${player.name} is not available")
        return player
    }

    /* The real server ignores most speaker commands for a speaker that is not there, and answers that they went well. */
    private fun reached(playerId: String): Speaker? = speakers[playerId]?.takeIf { it.available }

    private fun controllable(queueId: String): Queue {
        val queue = queues[queueId] ?: throw DevError(10, "Queue $queueId is not available")
        usable(queueId)
        return queue
    }

    /* A speaker that plays along has a queue of its own, which only a play takes up again. */
    private fun active(queueId: String): Queue {
        val queue = controllable(queueId)
        if (speakers.getValue(queueId).syncedTo != null) throw DevError(12, "Queue $queueId is not active")
        return queue
    }

    /* A speaker that plays along and is given music of its own leaves the group first. */
    private fun release(queue: Queue) {
        val player = speakers.getValue(queue.queueId)
        val leader = player.syncedTo?.let(speakers::getValue) ?: return
        leave(leader, player)
        playerUpdated(leader)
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
            queue.currentIndex == null || queue.ended -> startAt(queue, 0)
            else -> {
                release(queue)
                starting(queue)
            }
        }
    }

    private fun pause(queue: Queue) {
        settled(queue)
        queue.startsAt = null
        queue.soundsAt = null
        queue.state = State.PAUSED
        queue.pausedAt = queue.lastUpdated
        queueUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    /* As the real server on next and previous: the item is named at once, at its start and in the state the queue was in, and
       started a second later, when no other press followed. */
    private fun announce(queue: Queue, index: Int) {
        release(queue)
        left(queue)
        queue.begin(index)
        queue.lastUpdated = now()
        queue.startsAt = queue.lastUpdated + START_SECONDS
        queueUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    private fun startAt(queue: Queue, index: Int, position: Double? = null) {
        release(queue)
        left(queue)
        if (position == null) queue.begin(index) else queue.begin(index, position)
        fillAutoplay(queue)
        starting(queue)
    }

    /* Like the real server, a queue seek restarts the current item at the position, so it resumes a paused queue. */
    private fun seekTo(queue: Queue, position: Int) {
        val duration = queue.current?.media?.duration ?: throw DevError(12, "Queue has no item to seek in")
        if (position > duration) throw DevError(12, "Position $position exceeds the item duration $duration")
        queue.startsAt = null
        queue.elapsed = position.coerceAtLeast(0).toDouble()
        starting(queue)
    }

    private fun clear(queue: Queue) {
        left(queue)
        queue.items.clear()
        queue.sources.clear()
        queue.startsAt = null
        queue.soundsAt = null
        queue.currentIndex = null
        queue.ended = false
        queue.state = State.IDLE
        queue.elapsed = 0.0
        queue.lastUpdated = now()
        queue.shuffle = false
        queue.dynamic = false
        queueItemsUpdated(queue)
        playersOf(queue).forEach(::playerUpdated)
    }

    private fun playersOf(queue: Queue) = speakers.values.filter { it.activeSource == queue.queueId }

    fun tellOfPlayers(playerIds: Collection<String>) = synchronized(lock) { playerIds.mapNotNull(speakers::get).forEach(::playerUpdated) }

    private fun playerUpdated(player: Speaker) = event("player_updated", player.playerId, playerJson(player))

    private fun playerJson(player: Speaker) = playerJson(player, queues.getValue(player.activeSource), groupVolume(player), canGroupWith(player), is210)

    private fun queueJson(queue: Queue) = queueJson(queue, speakers.getValue(queue.queueId), processingOf(queue), is210)

    private fun processingOf(queue: Queue) = Processing(
        normalisation = queue.normalisation != "disabled",
        crossfade = queue.current?.crossfades ?: queue.crossfade,
        speed = queue.current?.speed ?: 1.0,
        ambientSound = queue.ambientSound,
        dspOff = speakers.values.filter { (it.dsp["enabled"] as? JsonPrimitive)?.booleanOrNull != true }.map { it.playerId }.toSet(),
    )

    private fun groupVolume(player: Speaker): Int {
        val members = player.groupMembers.ifEmpty { listOf(player.playerId) }.map(speakers::getValue)
        return members.maxOf { it.volume }
    }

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

    companion object {
        const val LIVING_ROOM = "dev-living-room"
        const val KITCHEN = "dev-kitchen"
        const val BEDROOM = "dev-bedroom"
        const val OFFICE = "dev-office"
        const val GARAGE = "dev-garage"
        const val WEB_PLAYER = "dev-web-player"
        const val SHOWN_WEB_PLAYER = "dev-shown-web-player"
        const val LIGHT = "dev-alcove-light"
    }
}
