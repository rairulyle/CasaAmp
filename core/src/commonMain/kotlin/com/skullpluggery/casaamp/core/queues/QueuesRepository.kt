package com.skullpluggery.casaamp.core.queues

import com.skullpluggery.casaamp.core.api.INVALID_COMMAND
import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.followSnapshot
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueExtras
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/* The server allows itself 60 s to look up what to play, then 5 s for the speaker to start. */
internal val playbackStartTimeout = 75.seconds

/* The server starts some lost streams again by itself. */
private val restartWait = 2.seconds

private const val QUEUES_DOMAIN = "player_queues"
internal const val VOLUME_NORMALIZATION = "volume_normalization"
internal const val CROSSFADE_DURATION = "crossfade_duration"

class QueuesRepository(
    private val client: MaClient,
    session: MaSession,
    private val clock: ServerClock,
    private val scope: CoroutineScope,
) {
    private val _queues = MutableStateFlow<Map<String, PlayerQueue>>(emptyMap())
    val queues: StateFlow<Map<String, PlayerQueue>> = _queues.asStateFlow()

    private val _readOn = MutableStateFlow<Int?>(null)

    /** The connection the queues were last read on; on a newer one they are still what the server said before it dropped. */
    val readOn: StateFlow<Int?> = _readOn.asStateFlow()

    /* The item of each queue at whose end another was heard to begin. Only touched where the events are followed. */
    private val begunAfter = mutableMapOf<String, String?>()

    private val _itemsChanged = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val itemsChanged: SharedFlow<String> = _itemsChanged.asSharedFlow()

    private val _stoppedEarly = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** The queues whose speaker stopped soon after a start asked for here, though nothing here stopped it. */
    val stoppedEarly: SharedFlow<String> = _stoppedEarly.asSharedFlow()

    init {
        scope.launch {
            session.state.collectLatest { state ->
                when (state) {
                    is SessionState.Ready -> follow(state.seq)
                    is SessionState.SignedOut -> _queues.value = emptyMap()
                    /* The end of a start is then not heard of. */
                    is SessionState.Connecting -> change { all -> all.mapValues { (_, queue) -> queue.copy(extras = QueueExtras()) } }
                }
            }
        }
        scope.launch {
            _queues.map { all -> all.values.mapNotNull { it.startChangesAt }.minOrNull() }.distinctUntilChanged().collectLatest { at ->
                if (at != null) passTime(at)
            }
        }
    }

    /* In steps, as the clock can still be set right. */
    private suspend fun passTime(at: Double) {
        while (clock.now() < at) delay((at - clock.now()).coerceAtMost(1.0).seconds + 1.milliseconds)
        change { all ->
            all.mapValues { (_, queue) -> queue.waitedUntil(at) }
        }
    }

    private fun change(next: (Map<String, PlayerQueue>) -> Map<String, PlayerQueue>) = _queues.update { before ->
        val now = clock.now()
        next(before).mapValues { (queueId, queue) -> queue.timedStart(before[queueId], now) }
    }

    suspend fun items(queueId: String, offset: Int, limit: Int = 500): List<QueueItem> =
        decodeList(
            client.call(
                "player_queues/items",
                queueArgs(queueId) {
                    put("offset", offset)
                    put("limit", limit)
                },
            ),
        )

    suspend fun playPause(queueId: String) {
        val pauses = _queues.value[queueId]?.state == PlaybackState.PLAYING
        if (pauses) endsHere(queueId)
        start("play_pause", queueId, if (pauses) Ask.NOTHING else Ask.PLAY)
    }

    suspend fun pause(queueId: String) {
        endsHere(queueId)
        command("pause", queueId)
    }

    /** Before a stop or a pause is sent from here. */
    fun endsHere(queueId: String) = changeQueue(queueId) { it.copy(startedAt = null) }

    suspend fun resume(queueId: String) = start("resume", queueId, Ask.PLAY)

    suspend fun next(queueId: String) = start("next", queueId)

    suspend fun previous(queueId: String) = start("previous", queueId)

    suspend fun skip(queueId: String, seconds: Int) = start("skip", queueId) { put("seconds", seconds) }

    suspend fun seek(queueId: String, position: Int) = start("seek", queueId) { put("position", position) }

    suspend fun playIndex(queueId: String, queueItemId: String) =
        start("play_index", queueId) { put("index", queueItemId) }

    suspend fun setShuffle(queueId: String, enabled: Boolean) =
        command("shuffle", queueId) { put("shuffle_enabled", enabled) }

    suspend fun setRepeat(queueId: String, mode: RepeatMode) =
        command("repeat", queueId) { put("repeat_mode", maJson.encodeToJsonElement(RepeatMode.serializer(), mode)) }

    /* From 2.11, turning it off also removes the tracks it added that are still to play. */
    suspend fun setAutoplay(queueId: String, enabled: Boolean) =
        command("autoplay", queueId) { put("autoplay_enabled", enabled) }

    suspend fun moveItem(queueId: String, queueItemId: String, shift: Int) =
        command("move_item", queueId) {
            put("queue_item_id", queueItemId)
            put("pos_shift", shift)
        }

    /* From 2.11 the end is before the tracks Autoplay added. */
    suspend fun moveToEnd(queueId: String, queueItemId: String) = command("move_item_end", queueId) { put("queue_item_id", queueItemId) }

    /* An item the speaker already holds can no longer be removed: 2.10 ignored the command, 2.11 refuses it. */
    suspend fun deleteItem(queueId: String, queueItemId: String) {
        try {
            command("delete_item", queueId) { put("item_id_or_index", queueItemId) }
        } catch (e: MaException) {
            if (e.errorCode != INVALID_COMMAND) throw e
        }
    }

    suspend fun clear(queueId: String) {
        endsHere(queueId)
        command("clear", queueId)
    }

    suspend fun saveAsPlaylist(queueId: String, name: String) = command("save_as_playlist", queueId) { put("name", name) }

    /* `shuffled` also turns the queue's own shuffle on; without it the server settles that itself. */
    suspend fun playMedia(queueId: String, uris: List<String>, option: PlayOption, startItem: String?, shuffled: Boolean = false) =
        start("play_media", queueId, if (option == PlayOption.PLAY || option == PlayOption.REPLACE) Ask.PLAY else Ask.NOTHING) {
            put("media", uris.singleOrNull()?.let(::JsonPrimitive) ?: JsonArray(uris.map(::JsonPrimitive)))
            put("option", option.wire)
            startItem?.let { put("start_item", it) }
            if (shuffled) put("shuffle", true)
        }

    suspend fun transfer(sourceQueueId: String, targetQueueId: String) {
        endsHere(sourceQueueId)
        client.call(
            "player_queues/transfer",
            buildJsonObject {
                put("source_queue_id", sourceQueueId)
                put("target_queue_id", targetQueueId)
            },
            timeout = playbackStartTimeout,
        )
    }

    /* A setting of the queue itself, over the server's default for every queue; music that plays restarts where it was. */
    suspend fun setNormalisation(queueId: String, on: Boolean) {
        client.call("config/player_queues/save", queueArgs(queueId) { putJsonObject("values") { put(VOLUME_NORMALIZATION, if (on) "enabled" else "disabled") } })
    }

    internal suspend fun config(queueId: String): JsonObject? = client.call("config/player_queues/get", queueArgs(queueId)) as? JsonObject

    /* What a queue follows wherever its own setting is "global". */
    internal suspend fun defaults(): JsonObject? = client.call("config/core/get", buildJsonObject { put("domain", QUEUES_DOMAIN) }) as? JsonObject

    /* The server has one length for every queue. */
    suspend fun setCrossfadeSeconds(seconds: Int) {
        client.call(
            "config/core/save",
            buildJsonObject {
                put("domain", QUEUES_DOMAIN)
                putJsonObject("values") { put(CROSSFADE_DURATION, seconds) }
            },
        )
    }

    /* The item that plays keeps the crossfade it started with. */
    suspend fun setCrossfade(queueId: String, on: Boolean) = command("crossfade", queueId) { put("crossfade_enabled", on) }

    /* Of the item that plays: the server remembers it, and the next spoken item takes it over. What plays starts again where it was. */
    suspend fun setSpeed(queueId: String, speed: Double) = start("set_playback_speed", queueId, Ask.NOTHING) { put("speed", speed) }

    suspend fun turnOffAmbientSound(queueId: String) = command("overlay", queueId) { put("enabled", false) }

    private suspend fun command(name: String, queueId: String, extra: JsonObjectBuilder.() -> Unit = {}) {
        client.call("player_queues/$name", queueArgs(queueId, extra))
    }

    private suspend fun start(name: String, queueId: String, ask: Ask = Ask.MOVE, extra: JsonObjectBuilder.() -> Unit = {}) =
        whileAsked(queueId, ask) { client.call("player_queues/$name", queueArgs(queueId, extra), timeout = playbackStartTimeout) }

    /** For a press on Play that goes to the speaker instead of its queue. */
    suspend fun whilePlayAsked(queueId: String, command: suspend () -> Unit) = whileAsked(queueId, Ask.PLAY, command)

    /** Before a stop is sent: what was asked for until then is not on its way any more. */
    fun forgetAsked(queueId: String) = changeQueue(queueId, PlayerQueue::withNothingAsked)

    /* MOVE is to another track or place. NOTHING leaves a queue that does not play as it is. */
    private enum class Ask { PLAY, MOVE, NOTHING }

    private suspend fun whileAsked(queueId: String, ask: Ask, command: suspend () -> Unit) {
        if (ask == Ask.NOTHING) return command()
        val toPlay = ask == Ask.PLAY
        var agreed = false
        changeQueue(queueId) { it.askedFor(toPlay) }
        try {
            command()
            agreed = true
        } finally {
            changeQueue(queueId) { it.answered(toPlay, agreed, clock.now()) }
        }
    }

    private fun changeQueue(queueId: String, next: (PlayerQueue) -> PlayerQueue) =
        change { all -> all[queueId]?.let { all + (queueId to next(it)) } ?: all }

    private suspend fun follow(connection: Int) = client.followSnapshot(
        "player_queues/all",
        onSnapshot = { reply ->
            val read = decodeList<PlayerQueue>(reply)
            change { before -> read.associate { it.queueId to it.askedAs(before[it.queueId]) } }
            _readOn.value = connection
        },
        onEvent = ::apply,
    )

    private fun apply(event: Incoming.Event): Boolean {
        when (event.event) {
            "queue_added", "queue_updated" -> put(decodeQueue(event.data) ?: return false)
            "queue_items_updated" -> {
                val queue = decodeQueue(event.data)
                queue?.let(::put)
                (queue?.queueId ?: event.objectId)?.let(_itemsChanged::tryEmit)
                return queue != null
            }
            "queue_time_updated" -> {
                // Until the clock is measured, the server's last elapsed time and stamp stay as a pair.
                if (!clock.measured) return true
                val queueId = event.objectId ?: return true
                val elapsed = (event.data as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: return true
                val stamp = clock.now()
                if (_queues.value[queueId]?.let { !it.startedBy(elapsed) || isOfAnotherTrack(elapsed, it, stamp) } == true) return true
                begunAfter.remove(queueId)
                change { queues ->
                    val queue = queues[queueId] ?: return@change queues
                    queues + (queueId to queue.copy(elapsedTime = elapsed, elapsedTimeLastUpdated = stamp, startsBy = null, gaveUpWaiting = false, tellsNoPosition = false))
                }
            }
        }
        return true
    }

    /* The event does not name its track: a speaker still busy with a long one can be heard of after a shorter one was
       announced, and a track that just began is heard of half a second before the server names it. The latter is passed
       over once only, as a track that is repeated begins again without another word. */
    private fun isOfAnotherTrack(elapsed: Double, queue: PlayerQueue, now: Double): Boolean {
        val duration = queue.currentItem?.duration?.takeIf { it > 0 } ?: return false
        if (elapsed > duration + TRACK_END_SECONDS) return true
        val justBegan = elapsed < TRACK_END_SECONDS && queue.positionAt(now) > maxOf(duration - TRACK_END_SECONDS, TRACK_END_SECONDS)
        val itemId = queue.currentItem?.queueItemId
        return justBegan && begunAfter.put(queue.queueId, itemId) != itemId
    }

    private fun put(queue: PlayerQueue) {
        val before = _queues.value[queue.queueId]
        change { all -> all + (queue.queueId to queue.heldUntilStarted(all[queue.queueId]).askedAs(all[queue.queueId])) }
        if (_queues.value[queue.queueId]?.stoppedEarly(before, clock.now()) == true) scope.launch { tellUnlessItStartsAgain(queue.queueId) }
    }

    private suspend fun tellUnlessItStartsAgain(queueId: String) {
        delay(restartWait)
        val queue = _queues.value[queueId] ?: return
        if (queue.state == PlaybackState.IDLE && !queue.isStarting && queue.startedAt != null) _stoppedEarly.tryEmit(queueId)
    }

    private fun decodeQueue(data: JsonElement?): PlayerQueue? =
        runCatching { maJson.decodeFromJsonElement(PlayerQueue.serializer(), data as JsonObject) }.getOrNull()

    private fun queueArgs(queueId: String, extra: JsonObjectBuilder.() -> Unit = {}) =
        buildJsonObject {
            put("queue_id", queueId)
            extra()
        }
}
