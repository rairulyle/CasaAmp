package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlin.concurrent.Volatile

private const val SELECTED_PLAYER_KEY = "selected_player"

private val byName = compareBy(String.CASE_INSENSITIVE_ORDER, Player::name)

private fun isListed(player: Player) =
    player.enabled && player.type != "protocol" && !player.hideInUi && !player.private

private fun pick(listed: List<Player>, chosenId: String?, previousId: String?): Player? =
    listed.firstOrNull { it.playerId == chosenId }
        ?: listed.firstOrNull { it.playerId == previousId }
        ?: listed.firstOrNull { it.available && it.playbackState == PlaybackState.PLAYING }
        ?: listed.firstOrNull { it.available }

private fun baseUrlOf(state: SessionState) = when (state) {
    is SessionState.Ready -> state.baseUrl
    is SessionState.Connecting -> state.baseUrl
    is SessionState.SignedOut -> ""
}

fun defaultPlayOption(mediaType: MediaType): PlayOption =
    if (mediaType == MediaType.TRACK) PlayOption.PLAY else PlayOption.REPLACE

class SelectedSpeaker(
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    clock: ServerClock,
    private val session: MaSession,
    private val settings: Settings,
    scope: CoroutineScope,
) {
    private val chosenId = MutableStateFlow(settings.getStringOrNull(SELECTED_PLAYER_KEY))
    private val transport = Transport(players, queues, clock)
    private val mutes = InFlight<Boolean>()
    @Volatile private var lastPosition = 0.0

    val speakers: StateFlow<List<Player>> = players.players
        .map { all -> all.filter(::isListed).sortedWith(byName) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val speakersLoaded: StateFlow<Boolean> = players.loaded

    /* Falling back to the previous pick before re-running the defaults keeps a fallback speaker
       steady while the chosen one is gone, instead of hopping to whichever speaker plays next. */
    val selected: StateFlow<Player?> = combine(speakers, chosenId, ::Pair)
        .runningFold(null as Player?) { previous, (listed, chosen) -> pick(listed, chosen, previous?.playerId) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val nowPlaying: StateFlow<NowPlaying?> =
        combine(selected, players.players, queues.queues, session.state) { player, all, queueMap, state ->
            player?.let { nowPlayingOf(sourceOf(it, all, queueMap), baseUrlOf(state)) }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    private val queueWatcher = QueueWatcher(
        queues = queues,
        queueId = nowPlaying.map { it?.queueId }.distinctUntilChanged(),
        readySeq = session.state.map { (it as? SessionState.Ready)?.seq }.filterNotNull(),
        scope = scope,
    )

    val queueList: StateFlow<QueueList?> = queueWatcher.list

    val speakerRows: StateFlow<List<SpeakerRow>> =
        combine(speakers, selected, players.players, nowPlaying) { listed, chosen, all, now ->
            speakerRows(listed, chosen, all, hasMusic = (now?.queueItemCount ?: 0) > 0)
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun select(playerId: String) {
        if (speakers.value.none { it.playerId == playerId && it.available }) return
        settings.putString(SELECTED_PLAYER_KEY, playerId)
        chosenId.value = playerId
    }

    /* Without a connection nothing reports a pause or a track change, so the position stops where it was last shown. */
    fun position(): Double {
        if (session.state.value !is SessionState.Ready) return lastPosition
        return (selectedSource()?.let(transport::position) ?: 0.0).also { lastPosition = it }
    }

    fun watchQueue(watching: Boolean) = queueWatcher.watch(watching)

    fun loadMoreQueue() = queueWatcher.loadMore()

    fun retryQueue() = queueWatcher.retry()

    suspend fun playPause() {
        selectedSource()?.let { transport.playPause(it) }
    }

    suspend fun next() {
        selectedSource()?.let { transport.next(it) }
    }

    suspend fun previous() {
        selectedSource()?.let { transport.previous(it) }
    }

    suspend fun skip(seconds: Int) {
        selectedSource()?.let { transport.skip(it, seconds) }
    }

    suspend fun seek(position: Int) {
        selectedSource()?.let { transport.seek(it, position) }
    }

    suspend fun toggleShuffle() {
        selectedSource()?.let { transport.toggleShuffle(it) }
    }

    suspend fun cycleRepeat() {
        selectedSource()?.let { transport.cycleRepeat(it) }
    }

    suspend fun playMedia(uris: List<String>, option: PlayOption, startItem: String? = null): Boolean {
        val chosen = selected.value ?: return false
        val all = players.players.value
        val player = all.firstOrNull { it.playerId == chosen.playerId } ?: chosen
        if (!player.available) return false
        queues.playMedia(leaderOf(player, all).playerId, uris, option, startItem)
        return true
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
        mutes.send(playerId, player.volumeMuted ?: false, Boolean::not) { players.setMuted(playerId, it) }
    }

    fun canGroup(playerId: String): Boolean = canJoin(groupTarget(), player(playerId))

    fun isGrouped(playerId: String): Boolean = isMemberOf(groupTarget(), playerId)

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

    private fun selectedSource(): PlaybackSource? {
        val chosen = selected.value ?: return null
        val all = players.players.value
        return sourceOf(all.firstOrNull { it.playerId == chosen.playerId } ?: chosen, all, queues.queues.value)
    }

    private fun activeQueueId() = selectedSource()?.activeQueue?.queueId
}
