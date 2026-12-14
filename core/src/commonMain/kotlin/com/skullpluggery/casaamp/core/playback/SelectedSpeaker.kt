package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.serverImageUrl
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val SELECTED_PLAYER_KEY = "selected_player"
private const val QUEUE_PAGE_SIZE = 500

data class NowPlaying(
    val player: Player,
    val queue: PlayerQueue?,
    val title: String,
    val subtitle: String,
    val baseUrl: String,
    val image: MediaImage?,
    val imageUrl: String?,
    val duration: Int?,
    val isPlaying: Boolean,
    val canSeek: Boolean,
    val hasQueue: Boolean,
    val audioFormat: AudioFormat?,
) {
    fun artUrl(size: ArtSize): String? = artworkUrl(baseUrl, image, size) ?: serverImageUrl(baseUrl, imageUrl)
}

data class QueueList(val queueId: String, val items: List<QueueItem>, val total: Int, val currentItemId: String?)

private data class LoadedQueue(val queueId: String, val items: List<QueueItem>)

/* The server reports a seek only with its next event, so a skip made before then builds on the last target sent. */
private data class SkipTarget(val queueId: String, val itemId: String?, val stamp: Double, val position: Int)

private val byName = compareBy(String.CASE_INSENSITIVE_ORDER, Player::name)

private fun isListed(player: Player) =
    player.enabled && player.type != "protocol" && !player.hideInUi && !player.private

private fun pick(listed: List<Player>, chosenId: String?, previousId: String?): Player? =
    listed.firstOrNull { it.playerId == chosenId }
        ?: listed.firstOrNull { it.playerId == previousId }
        ?: listed.firstOrNull { it.available && it.playbackState == PlaybackState.PLAYING }
        ?: listed.firstOrNull { it.available }

private fun leaderOf(player: Player, all: List<Player>): Player {
    val leaderId = player.syncedTo ?: player.activeGroup ?: return player
    return all.firstOrNull { it.playerId == leaderId } ?: player
}

private fun baseUrlOf(state: SessionState) = when (state) {
    is SessionState.Ready -> state.baseUrl
    is SessionState.Connecting -> state.baseUrl
    is SessionState.SignedOut -> ""
}

private fun subtitleOf(media: PlayerMedia?) =
    listOfNotNull(media?.artist, media?.album).filter { it.isNotEmpty() }.joinToString(" · ")

private fun nowPlayingOf(
    player: Player,
    all: List<Player>,
    queues: Map<String, PlayerQueue>,
    baseUrl: String,
): NowPlaying {
    val leader = leaderOf(player, all)
    val queue = leader.activeSource?.let(queues::get) ?: queues[leader.playerId]
    val queueIsSource = leader.activeSource == null || leader.activeSource == queue?.queueId
    val item = queue?.currentItem?.takeIf { queueIsSource }
    val media = leader.currentMedia
    if (item == null) {
        return NowPlaying(
            player = player,
            queue = queue,
            title = media?.title.orEmpty(),
            subtitle = subtitleOf(media),
            baseUrl = baseUrl,
            image = null,
            imageUrl = media?.imageUrl,
            duration = media?.duration,
            isPlaying = player.available && leader.playbackState == PlaybackState.PLAYING,
            canSeek = false,
            hasQueue = false,
            audioFormat = null,
        )
    }
    val duration = item.duration ?: media?.duration
    return NowPlaying(
        player = player,
        queue = queue,
        title = item.title,
        subtitle = item.subtitle,
        baseUrl = baseUrl,
        image = item.art,
        imageUrl = media?.imageUrl,
        duration = duration,
        isPlaying = player.available && queue.state == PlaybackState.PLAYING,
        canSeek = (duration ?: 0) > 0,
        hasQueue = true,
        audioFormat = item.streamDetails?.audioFormat,
    )
}

private fun nextRepeat(mode: RepeatMode) = when (mode) {
    RepeatMode.OFF, RepeatMode.UNKNOWN -> RepeatMode.ALL
    RepeatMode.ALL -> RepeatMode.ONE
    RepeatMode.ONE -> RepeatMode.OFF
}

class SelectedSpeaker(
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val clock: ServerClock,
    session: MaSession,
    private val settings: Settings,
    private val scope: CoroutineScope,
) {
    private val chosenId = MutableStateFlow(settings.getStringOrNull(SELECTED_PLAYER_KEY))
    private val watching = MutableStateFlow(false)
    private val loaded = MutableStateFlow<LoadedQueue?>(null)
    private val queueLoading = Mutex()
    private val lastSkip = MutableStateFlow<SkipTarget?>(null)

    val speakers: StateFlow<List<Player>> = players.players
        .map { all -> all.filter(::isListed).sortedWith(byName) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /* Falling back to the previous pick before re-running the defaults keeps a fallback speaker
       steady while the chosen one is gone, instead of hopping to whichever speaker plays next. */
    val selected: StateFlow<Player?> = combine(speakers, chosenId, ::Pair)
        .runningFold(null as Player?) { previous, (listed, chosen) -> pick(listed, chosen, previous?.playerId) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val nowPlaying: StateFlow<NowPlaying?> =
        combine(selected, players.players, queues.queues, session.state) { player, all, queueMap, state ->
            player?.let { nowPlayingOf(it, all, queueMap, baseUrlOf(state)) }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    val queueList: StateFlow<QueueList?> = combine(loaded, queues.queues) { page, queueMap ->
        page?.let {
            val queue = queueMap[it.queueId]
            QueueList(it.queueId, it.items, queue?.itemCount ?: it.items.size, queue?.currentItem?.queueItemId)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        val readySeq = session.state.map { (it as? SessionState.Ready)?.seq }.filterNotNull()
        val activeQueueId = nowPlaying.map { it?.queue?.queueId }.distinctUntilChanged()
        scope.launch {
            combine(watching, activeQueueId, readySeq) { watch, queueId, seq -> (if (watch) queueId else null) to seq }
                .distinctUntilChanged()
                .collectLatest { (queueId) -> watchItems(queueId) }
        }
    }

    fun select(playerId: String) {
        if (speakers.value.none { it.playerId == playerId && it.available }) return
        settings.putString(SELECTED_PLAYER_KEY, playerId)
        chosenId.value = playerId
    }

    fun position(): Double = transportQueue()?.positionAt(clock.now()) ?: 0.0

    fun watchQueue(watching: Boolean) {
        this.watching.value = watching
    }

    fun loadMoreQueue() {
        if (!watching.value) return
        scope.launch {
            queueLoading.withLock {
                val current = loaded.value ?: return@withLock
                val total = queues.queues.value[current.queueId]?.itemCount ?: return@withLock
                if (current.items.size >= total) return@withLock
                val page = fetchPage(current.queueId, current.items.size) ?: return@withLock
                loaded.compareAndSet(current, current.copy(items = (current.items + page).distinctBy { it.queueItemId }))
            }
        }
    }

    suspend fun playPause() {
        val now = nowPlaying.value ?: return
        val queueId = transportQueue()?.queueId
        if (queueId != null) queues.playPause(queueId) else players.playPause(now.player.playerId)
    }

    suspend fun next() {
        transportQueue()?.let { queues.next(it.queueId) }
    }

    suspend fun previous() {
        transportQueue()?.let { queues.previous(it.queueId) }
    }

    suspend fun skip(seconds: Int) {
        val queue = transportQueue() ?: return
        val duration = nowPlaying.value?.duration?.takeIf { it > 0 }
        if (duration == null) {
            queues.skip(queue.queueId, seconds)
            return
        }
        val itemId = queue.currentItem?.queueItemId
        val target = lastSkip.updateAndGet { last ->
            val base = last
                ?.takeIf { it.queueId == queue.queueId && it.itemId == itemId && it.stamp == queue.elapsedTimeLastUpdated }
                ?.position?.toDouble()
                ?: queue.positionAt(clock.now())
            SkipTarget(queue.queueId, itemId, queue.elapsedTimeLastUpdated, (base + seconds).toInt().coerceIn(0, duration - 1))
        }!!
        queues.seek(queue.queueId, target.position)
    }

    suspend fun seek(position: Int) {
        transportQueue()?.let { queues.seek(it.queueId, position) }
    }

    suspend fun toggleShuffle() {
        transportQueue()?.let { queues.setShuffle(it.queueId, !it.shuffleEnabled) }
    }

    suspend fun cycleRepeat() {
        transportQueue()?.let { queues.setRepeat(it.queueId, nextRepeat(it.repeatMode)) }
    }

    suspend fun play(queueItemId: String) {
        activeQueueId()?.let { queues.playIndex(it, queueItemId) }
    }

    suspend fun playNext(queueItemId: String) {
        activeQueueId()?.let { queues.moveItem(it, queueItemId, 0) }
    }

    suspend fun move(queueItemId: String, shift: Int) {
        activeQueueId()?.let { queues.moveItem(it, queueItemId, shift) }
    }

    suspend fun remove(queueItemId: String) {
        activeQueueId()?.let { queues.deleteItem(it, queueItemId) }
    }

    suspend fun clearQueue() {
        activeQueueId()?.let { queues.clear(it) }
    }

    suspend fun changeVolume(playerId: String, delta: Int) {
        if (selected.value == null) return
        val level = player(playerId)?.volumeLevel ?: return
        players.setVolume(playerId, level + delta)
    }

    suspend fun toggleMuted(playerId: String) {
        if (selected.value == null) return
        val player = player(playerId) ?: return
        players.setMuted(playerId, !(player.volumeMuted ?: false))
    }

    fun canGroup(playerId: String): Boolean {
        val target = groupTarget() ?: return false
        val candidate = player(playerId)?.takeIf { it.available && it.playerId != target.playerId } ?: return false
        return candidate.playerId in target.canGroupWith || candidate.provider in target.canGroupWith
    }

    fun isGrouped(playerId: String): Boolean {
        val target = groupTarget() ?: return false
        return playerId != target.playerId && playerId in target.groupMembers
    }

    suspend fun toggleGroup(playerId: String) {
        val target = groupTarget() ?: return
        when {
            isGrouped(playerId) -> players.setMembers(target.playerId, remove = listOf(playerId))
            canGroup(playerId) -> players.setMembers(target.playerId, add = listOf(playerId))
        }
    }

    suspend fun moveQueueTo(playerId: String) {
        val source = activeQueueId() ?: return
        if (speakers.value.none { it.playerId == playerId && it.available }) return
        if (source != playerId) queues.transfer(source, playerId)
        select(playerId)
    }

    private fun player(playerId: String) = players.players.value.firstOrNull { it.playerId == playerId }

    private fun groupTarget() = selected.value?.let { leaderOf(it, players.players.value) }

    private fun activeQueueId() = nowPlaying.value?.queue?.queueId

    private fun transportQueue() = nowPlaying.value?.takeIf { it.hasQueue }?.queue

    private suspend fun watchItems(queueId: String?) {
        if (queueId == null) {
            loaded.value = null
            return
        }
        if (loaded.value?.queueId != queueId) loaded.value = null
        merge(flowOf(queueId), queues.itemsChanged.filter { it == queueId }).collectLatest { reload(queueId) }
    }

    private suspend fun reload(queueId: String) = queueLoading.withLock {
        val alreadyLoaded = loaded.value?.takeIf { it.queueId == queueId }?.items?.size ?: 0
        val currentIndex = queues.queues.value[queueId]?.currentIndex ?: 0
        val wanted = maxOf(alreadyLoaded, currentIndex + 1)
        val items = mutableListOf<QueueItem>()
        do {
            val page = fetchPage(queueId, items.size) ?: return@withLock
            items += page
        } while (page.size == QUEUE_PAGE_SIZE && items.size < wanted)
        loaded.value = LoadedQueue(queueId, items.distinctBy { it.queueItemId })
    }

    private suspend fun fetchPage(queueId: String, offset: Int): List<QueueItem>? = try {
        queues.items(queueId, offset, QUEUE_PAGE_SIZE)
    } catch (_: MaException) {
        null
    } catch (_: NotConnectedException) {
        null
    }
}
