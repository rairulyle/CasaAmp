package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.QUEUE_EMPTY
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.Progress
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.queues.isStarting
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.session.isAtLeast
import com.skullpluggery.casaamp.core.tags.TapSpeaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

private const val DEVICE_CHOICE_KEY = "selected_player"
private const val OWN_PLAYER_KEY = "own_player_id"

private val byName = compareBy(String.CASE_INSENSITIVE_ORDER, Player::name)

/* The player types Music Assistant plays to; it refuses lights, displays, controllers and other clients without
   audio. `stereo_pair` is what servers before 2.11 call `multi_channel`; empty is a player without a type. */
private val audioPlayerTypes = setOf("", "player", "multi_channel", "stereo_pair", "group")

// The server registers this device's own player as hidden, so it is listed in spite of that.
private fun isListed(player: Player, ownId: String?) =
    player.enabled && player.type in audioPlayerTypes && (player.playerId == ownId || !player.hideInUi)

/* On a cold start this device's own player takes a few seconds to connect and be listed; until then, or
   until the local speaker gives up, no other room is selected by default. */
private val ownPlayerWait = 8.seconds

private val queueWait = 5.seconds

private val stopWait = 3.seconds

/* The server moves the members of a group one update at a time, so a speaker can look alone for a moment, for example
   while another one takes over the lead. */
private val aloneAfter = 2.seconds

private val aloneWait = 5.seconds

private const val END_OF_TRACK_VERSION = "2.11.0"

/* The first version known to give a playing group another leader when its leader is taken out; one without that stops them all. */
private const val HAND_OVER_VERSION = "2.10.16"

/* The next chapter is waited for by the position of now, which the server can move without a word, by another speed for
   instance: so it is looked at again now and then. */
private val chapterWait = 30.seconds
private val chapterStep = 0.5.seconds

/* This device's player for one account: what was seen of another one says nothing about it. */
private data class OwnPlayer(val id: String?, val accountId: String?)

private fun isLive(state: SessionState, readOn: Int?): Boolean = state is SessionState.Ready && state.seq == readOn

private data class PickInputs(
    val listed: List<Player>,
    val chosenId: String?,
    val ownPlayer: OwnPlayer,
    val starting: Boolean,
    val ownUnusable: Boolean,
)

private data class Pick(val player: Player? = null, val ownSeen: OwnPlayer? = null, val waitingForOwn: Boolean = false)

/* While the speaker the user chose is gone, nothing is selected unless this device's own player can stand in: a command
   meant for one room must not reach another. Only a user who never chose gets a default, and keeping the previous pick
   before running the defaults again stops it from hopping to whichever speaker plays next. From 2.11 the server removes this
   device's own player while it is disconnected with an empty queue, for as long as the app is in the background:
   once it has been available, only the local speaker giving up ends the wait for it. */
private fun pick(previous: Pick, inputs: PickInputs): Pick = with(inputs) {
    val ownId = ownPlayer.id
    val own = listed.firstOrNull { it.playerId == ownId && it.available }
    val ownSeen = if (own != null) ownPlayer else previous.ownSeen
    val waiting = ownId != null && own == null && !ownUnusable &&
        (chosenId == null || chosenId == ownId) && (starting || ownSeen == ownPlayer)
    val player = listed.firstOrNull { it.playerId == chosenId } ?: own ?: if (chosenId == null) {
        listed.firstOrNull { it.playerId == previous.player?.playerId } ?: fallback(listed).takeUnless { waiting }
    } else {
        null
    }
    Pick(player, ownSeen, waiting)
}

private fun fallback(listed: List<Player>): Player? =
    listed.firstOrNull { it.available && it.playbackState == PlaybackState.PLAYING } ?: listed.firstOrNull { it.available }

fun defaultPlayOption(mediaType: MediaType): PlayOption =
    if (mediaType == MediaType.TRACK) PlayOption.PLAY else PlayOption.REPLACE

/* An endless mix of an artist, album or track is a playlist that Music Assistant's built-in provider makes up from
   that item's own uri; it replaces the deprecated `radio_mode` of play_media. */
fun endlessMixOf(itemUri: String): String = "$ENDLESS_MIX_PROVIDER://playlist/$itemUri"

fun hasEndlessMix(mediaType: MediaType): Boolean = mediaType in setOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK)

@OptIn(ExperimentalCoroutinesApi::class)
class SelectedSpeaker(
    private val players: PlayersRepository,
    private val queues: QueuesRepository,
    private val clock: ServerClock,
    private val session: MaSession,
    private val settings: Settings,
    private val devicePreferences: Preferences,
    scope: CoroutineScope,
) {
    private val preferences = devicePreferences.accounts
    private val storedOwnId = MutableStateFlow(settings.getStringOrNull(OWN_PLAYER_KEY))
    private val ownSpeakerGaveUp = MutableStateFlow(false)
    private val transport = Transport(players, queues, clock)
    private val grouping = Grouping(players, session)
    private val mutes = InFlight<Boolean>()
    private val asks = Asks(clock::now)
    private val moves = MutableStateFlow(0)
    @Volatile private var lastPosition: ShownPosition? = null
    @Volatile private var lastOwnPosition: ShownPosition? = null

    /* Null also while this device is not used as a speaker. */
    val ownPlayerId: StateFlow<String?> = combine(storedOwnId, devicePreferences.useAsSpeaker) { id, on -> id.takeIf { on } }
        .stateIn(scope, SharingStarted.Eagerly, storedOwnId.value.takeIf { devicePreferences.useAsSpeaker.value })

    private val switchedOffId: Flow<String?> =
        combine(storedOwnId, devicePreferences.useAsSpeaker) { id, on -> id.takeUnless { on } }.distinctUntilChanged()

    val speakers: StateFlow<List<Player>> = combine(players.players, ownPlayerId, switchedOffId) { all, ownId, offId ->
        val (own, others) = all.filter { it.playerId != offId && isListed(it, ownId) }.partition { it.playerId == ownId }
        own + others.sortedWith(byName)
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val speakersLoaded: StateFlow<Boolean> = players.loaded

    /* Switched off here, or disabled on the server. */
    val ownDisabled: StateFlow<Boolean> = combine(
        devicePreferences.useAsSpeaker,
        combine(session.state, ownPlayerId, players.players) { state, ownId, all ->
            ownId.takeIf { state is SessionState.Ready && all.none { player -> player.playerId == it } }
        }.distinctUntilChanged()
            .mapLatest { ownId -> ownId != null && players.isDisabled(ownId) },
    ) { on, disabled -> !on || disabled }
        .stateIn(scope, SharingStarted.Eagerly, !devicePreferences.useAsSpeaker.value)

    private val readyGrace: Flow<Boolean> = session.state.map { it is SessionState.Ready }
        .distinctUntilChanged()
        .transformLatest { ready ->
            emit(true)
            if (ready) {
                delay(ownPlayerWait)
                emit(false)
            }
        }

    private val ownUnusable: Flow<Boolean> = combine(ownSpeakerGaveUp, ownDisabled) { gaveUp, disabled -> gaveUp || disabled }

    private val activeAccountId: Flow<String?> = session.accounts.map { accounts -> accounts.firstOrNull { it.active }?.id }.distinctUntilChanged()

    private val ownPlayer: Flow<OwnPlayer> = combine(ownPlayerId, activeAccountId, ::OwnPlayer)

    private val chosenId: Flow<String?> = activeAccountId.flatMapLatest { accountId ->
        if (accountId == null) return@flatMapLatest flowOf(null)
        adoptDeviceChoice(accountId)
        combine(preferences.choices(accountId), switchedOffId) { choices, offId -> choices.speaker.takeUnless { it == offId } }.distinctUntilChanged()
    }

    private val picked: StateFlow<Pick> = combine(speakers, chosenId, ownPlayer, readyGrace, ownUnusable, ::PickInputs)
        .runningFold(Pick(), ::pick)
        .stateIn(scope, SharingStarted.Eagerly, Pick())

    val waitingForOwn: StateFlow<Boolean> = picked.map { it.waitingForOwn }.stateIn(scope, SharingStarted.Eagerly, false)

    val selected: StateFlow<Player?> = picked.map { it.player }.stateIn(scope, SharingStarted.Eagerly, null)

    val isOwnSelected: StateFlow<Boolean> = combine(selected, ownPlayerId) { player, ownId ->
        player != null && player.playerId == ownId
    }.stateIn(scope, SharingStarted.Eagerly, false)

    val playingNow: StateFlow<PlayingNow?> =
        combine(selected, players.players, queues.queues, session.state) { player, all, queueMap, state ->
            Playing(player?.let { sourceOf(it, all, queueMap) }, state)
        }.withChapters { lastPosition }.stateIn(scope, SharingStarted.Eagerly, null)

    val nowPlaying: StateFlow<NowPlaying?> = playingNow.map { it?.track }.stateIn(scope, SharingStarted.Eagerly, null)

    /** The name of the selected speaker each time it stops soon after a start asked for here, though nothing here stopped it. */
    val stoppedEarly: Flow<String> = queues.stoppedEarly.mapNotNull { queueId -> nowPlaying.value?.takeIf { it.queueId == queueId }?.speakerName }

    /* What the user asked for here that is not heard yet, for as long as the server has not answered. */
    val askedMusic: StateFlow<AskedMusic?> = combine(selected, players.players, asks.latest) { player, all, latest ->
        player?.let { latest[groupLeaderOf(it, all).playerId] }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /* False while what shows here is still from before the connection of now, or there is none. */
    val live: StateFlow<Boolean> = combine(session.state, queues.readOn, ::isLive).stateIn(scope, SharingStarted.Eagerly, false)

    val sleepTimer: StateFlow<SleepTimer> =
        combine(selected, players.players) { player, all -> player?.let { sleepTimerHolder(groupLeaderOf(it, all), all) }?.reportedSleepTimer() }
            .distinctUntilChanged()
            .flatMapLatest { it?.shown(clock) ?: flowOf(SleepTimer.Off) }
            .stateIn(scope, SharingStarted.Eagerly, SleepTimer.Off)

    /* The server refuses the end of a track that is not playing or paused, and one of unknown length. */
    val canStopAtEnd: StateFlow<Boolean> = combine(selected, players.players, queues.queues, session.state) { player, all, queueMap, state ->
        val source = player?.let { sourceOf(it, all, queueMap) }
        source?.transportQueue?.state in setOf(PlaybackState.PLAYING, PlaybackState.PAUSED) && (source?.duration ?: 0) > 0 &&
            (state as? SessionState.Ready)?.server?.isAtLeast(END_OF_TRACK_VERSION) == true
    }.stateIn(scope, SharingStarted.Eagerly, false)

    val ownPlayingNow: StateFlow<PlayingNow?> =
        combine(ownPlayerId, players.players, queues.queues, session.state) { ownId, all, queueMap, state ->
            Playing(all.firstOrNull { it.playerId == ownId }?.let { sourceOf(it, all, queueMap) }, state)
        }.withChapters { lastOwnPosition }.stateIn(scope, SharingStarted.Eagerly, null)

    val ownNowPlaying: StateFlow<NowPlaying?> = ownPlayingNow.map { it?.track }.stateIn(scope, SharingStarted.Eagerly, null)

    /* False only once this device has played alone for `aloneAfter`. */
    val ownGrouped: StateFlow<Boolean> = combine(ownPlayerId, players.players, ::playsWithOthers)
        .distinctUntilChanged()
        .transformLatest { grouped ->
            if (!grouped) delay(aloneAfter)
            emit(grouped)
        }.stateIn(scope, SharingStarted.Eagerly, false)

    /* Whether what the selected speaker plays is what this device plays. */
    val selectedPlaysHere: StateFlow<Boolean> = combine(selected, ownPlayerId, players.players) { player, ownId, all ->
        player != null && playTogether(player.playerId, ownId, all)
    }.stateIn(scope, SharingStarted.Eagerly, false)

    private class Playing(val source: PlaybackSource?, val state: SessionState)

    /* The server does not tell when a chapter begins. */
    private fun Flow<Playing>.withChapters(last: () -> ShownPosition?): Flow<PlayingNow?> = transformLatest { playing ->
        val source = playing.source ?: return@transformLatest emit(null)
        do {
            val progress = source.transportQueue?.progress
            val position = positionOf(source.player.playerId, progress, last()).seconds
            emit(PlayingNow(nowPlayingOf(source, playing.state.baseUrl, position), playingStreamOf(source), progress))
            val wait = if (playing.state is SessionState.Ready && source.isPlaying) source.untilNextChapter(position) else null
            wait?.let { delay(it.coerceAtMost(chapterWait)) }
        } while (wait != null)
    }

    private fun PlaybackSource.untilNextChapter(position: Double) = chapters.nextStart(position)?.let { next ->
        ((next - position) / (transportQueue?.playbackSpeed?.takeIf { it > 0 } ?: 1.0)).seconds.coerceAtLeast(chapterStep)
    }

    private val _playsAskedHere = MutableStateFlow(0)

    /* How often the user of this device asked for music that it plays too. */
    val playsAskedHere: StateFlow<Int> = _playsAskedHere.asStateFlow()

    private fun asked(player: Player?) {
        if (player != null && playTogether(player.playerId, ownPlayerId.value, players.players.value)) _playsAskedHere.update { it + 1 }
    }

    private suspend fun toggle(source: PlaybackSource) {
        if (source.ignoresPlayPause) return
        if (!source.isPlaying) asked(source.player)
        transport.playPause(source)
    }

    private val queueWatcher = QueueWatcher(
        queues = queues,
        queueId = nowPlaying.map { it?.queueId }.distinctUntilChanged(),
        readySeq = session.state.map { (it as? SessionState.Ready)?.seq }.filterNotNull(),
        scope = scope,
    )

    val queueList: StateFlow<QueueList?> = queueWatcher.list

    private val playersAndQueues: Flow<Pair<List<Player>, Map<String, PlayerQueue>>> = combine(players.players, queues.queues, ::Pair)

    val speakerRows: StateFlow<List<SpeakerRow>> =
        combine(speakers, selected, playersAndQueues, nowPlaying, ownPlayerId) { listed, chosen, (all, queueMap), now, ownId ->
            speakerRows(listed, chosen, all, queueMap, hasMusic = (now?.queueItemCount ?: 0) > 0, ownId)
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Null when no speaker can play together with the selected one. */
    val group: StateFlow<SpeakerGroup?> =
        combine(speakers, selected, playersAndQueues, ownPlayerId, grouping.changes) { listed, chosen, (all, queueMap), ownId, changes ->
            chosen?.let { speakerGroupOf(it, listed, all, queueMap, ownId, changes) }
        }.stateIn(scope, SharingStarted.Eagerly, null)

    /** What the volume keys change while the app is open; null while they are the system's. */
    val volumeTarget: StateFlow<VolumeTarget?> = combine(selected, ownPlayerId, players.players, session.state) { chosen, ownId, all, state ->
        if (state is SessionState.Ready) volumeTargetOf(chosen, ownId, all) else null
    }.stateIn(scope, SharingStarted.Eagerly, null)

    fun select(playerId: String) {
        if (speakers.value.any { it.playerId == playerId && it.available }) choose(playerId)
    }

    private fun choose(playerId: String) {
        session.accountId.ifEmpty { null }?.let { accountId -> preferences.update(accountId) { it.copy(speaker = playerId) } }
    }

    /* Versions before the choice was kept per account had one for the whole device. */
    private fun adoptDeviceChoice(accountId: String) {
        val playerId = settings.getStringOrNull(DEVICE_CHOICE_KEY) ?: return
        preferences.update(accountId) { if (it.speaker == null) it.copy(speaker = playerId) else it }
        settings.remove(DEVICE_CHOICE_KEY)
    }

    fun setOwnSpeakerGaveUp(gaveUp: Boolean) {
        ownSpeakerGaveUp.value = gaveUp
    }

    fun setOwnPlayerId(id: String?) {
        if (id == null) settings.remove(OWN_PLAYER_KEY) else settings.putString(OWN_PLAYER_KEY, id)
        val before = storedOwnId.value
        if (id != null && before != null && id != before) preferences.updateAll { if (it.speaker == before) it.copy(speaker = id) else it }
        storedOwnId.value = id
    }

    /* The choice of this device is kept while it is off, so it is selected again once it is back. Without an answer from
       the server the music here still ends, when the speaker disconnects. */
    suspend fun setUseAsSpeaker(on: Boolean) {
        if (!on && ownSource()?.isPlaying == true) withTimeoutOrNull(stopWait) { attempt { stopOwn() } }
        devicePreferences.setUseAsSpeaker(on)
    }

    /** A speaker that plays along leaves its group, so the other rooms go on; one that leads it or plays alone pauses.
     *  True only when it paused: false when it left, or is not listed. */
    suspend fun stopOwn(): Boolean {
        val source = ownSource() ?: return false
        val ownId = source.player.playerId
        val leaderId = source.leader.playerId
        if (leaderId == ownId) transport.pause(source) else players.setMembers(leaderId, remove = listOf(ownId))
        return leaderId == ownId
    }

    /** Of the track in `of`, whatever plays by now: a title and its position are to come from the same one. */
    fun position(of: PlayingNow? = playingNow.value): Double = positionOf(of, lastPosition).also { lastPosition = it }?.seconds ?: 0.0

    fun ownPosition(of: PlayingNow? = ownPlayingNow.value): Double = positionOf(of, lastOwnPosition).also { lastOwnPosition = it }?.seconds ?: 0.0

    private fun positionOf(now: PlayingNow?, last: ShownPosition?): ShownPosition? = now?.let { positionOf(it.track.speakerId, it.progress, last) }

    private data class ShownPosition(val playerId: String, val progress: Progress?, val seconds: Double)

    /* Without a connection nothing reports a pause or a track change, so until the queues are read on the next one a
       speaker's position stops where it was last shown, or where it should be when it is first shown. */
    private fun positionOf(playerId: String, progress: Progress?, last: ShownPosition?): ShownPosition =
        last?.takeIf { !isLive(session.state.value, queues.readOn.value) && it.playerId == playerId && it.progress == progress }
            ?: ShownPosition(playerId, progress, progress?.at(clock.now()) ?: 0.0)

    fun watchQueue(watching: Boolean) = queueWatcher.watch(watching)

    fun loadMoreQueue() = queueWatcher.loadMore()

    fun retryQueue() = queueWatcher.retry()

    suspend fun playPause() {
        selectedSource()?.let { toggle(it) }
    }

    suspend fun playSelected() {
        selected.value?.let { playSpeaker(it.playerId) }
    }

    suspend fun pauseSelected() {
        selected.value?.let { pause(it.playerId) }
    }

    /** For the button on a speaker's own row, which leaves the selection as it is. */
    suspend fun playPauseSpeaker(playerId: String) {
        val source = sourceOf(playerId)?.takeIf { it.player.available && !it.ignoresPlayPause } ?: return
        if (source.isPlaying) pause(playerId) else playSpeaker(playerId)
    }

    private suspend fun pause(playerId: String) {
        sourceOf(playerId)?.activeQueue?.let { queues.endsHere(it.queueId) }
        players.pause(playerId)
    }

    /** Null when there was nothing to stop. */
    suspend fun stopSpeaker(playerId: String): Stopped? {
        val source = sourceOf(playerId) ?: return null
        val reach = source.stops ?: return null
        source.activeQueue?.queueId?.let {
            asks.forget(it)
            queues.forgetAsked(it)
        }
        players.stop(playerId)
        return Stopped(source.leader.name, reach)
    }

    /* The server goes on with a paused speaker, starts the queue of a stopped one again and leaves one that plays alone,
       where resuming the queue would start its stream afresh each time. */
    suspend fun playSpeaker(playerId: String) {
        val source = sourceOf(playerId)
        if (source?.isStarting == true) return
        asked(player(playerId))
        val queueId = source?.activeQueue?.queueId ?: return players.play(playerId)
        queues.whilePlayAsked(queueId) { players.play(playerId) }
    }

    /** Null while the speaker is not here to play. */
    fun tapSpeaker(playerId: String): TapSpeaker? =
        sourceOf(playerId)?.takeIf { source -> source.player.available && speakers.value.any { it.playerId == playerId } }?.let {
            TapSpeaker(
                id = playerId,
                leaderId = it.leader.playerId,
                isPlaying = it.isPlaying,
                playsQueue = it.transportQueue != null,
                holdsMusic = it.title.isNotBlank() || (it.activeQueue?.itemCount ?: 0) > 0,
            )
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

    /** False when this device's player is not listed, so nothing could be paused. */
    suspend fun pauseOwn(): Boolean {
        transport.pause(ownSource() ?: return false)
        return true
    }

    suspend fun resumeOwn() = onOwn { transport.resume(it) }

    /** For the user; `resumeOwn` is for the app itself. What plays already is left alone: resuming it would start it afresh. */
    suspend fun playOwn() = onOwn {
        if (!it.isStarting && !it.isPlaying) {
            asked(it.player)
            transport.resume(it)
        }
    }

    suspend fun playPauseOwn() = onOwn { toggle(it) }

    suspend fun nextOwn() = onOwn { transport.next(it) }

    suspend fun previousOwn() = onOwn { transport.previous(it) }

    suspend fun skipOwn(seconds: Int) = onOwn { transport.skip(it, seconds) }

    suspend fun seekOwn(position: Int) = onOwn { transport.seek(it, position) }

    suspend fun toggleShuffleOwn() = onOwn { transport.toggleShuffle(it) }

    suspend fun cycleRepeatOwn() = onOwn { transport.cycleRepeat(it) }

    /** Takes this device out of its group without silencing the others, and returns once it is alone. A group it leads goes on
     *  without it, with its queue, where the server can do that; else only one that is silent is let go. False when it cannot
     *  leave like that, and nothing was changed, or when that does not show in time. */
    suspend fun leaveOthers(): Boolean {
        val source = ownSource() ?: return false
        val own = source.player
        if (!isTogether(own.playerId, players.players.value)) return true
        val followed = followedBy(own)
        if (followed == null && (source.isPlaying || source.isStarting) && !canHandOver(source)) return false
        val leaving = if (followed == null && !handsOver()) followersOf(own) else listOf(own.playerId)
        try {
            players.setMembers(followed ?: own.playerId, remove = leaving)
        } catch (_: MaException) {
            return false
        }
        return withTimeoutOrNull(aloneWait) { players.players.first { !isTogether(own.playerId, it) } } != null
    }

    /* The server ends a group whose queue is idle, also while it works on starting it. */
    private fun canHandOver(source: PlaybackSource): Boolean = handsOver() &&
        source.activeQueue?.let { it.queueId == source.player.playerId && it.state in setOf(PlaybackState.PLAYING, PlaybackState.PAUSED) } == true

    private fun handsOver() = (session.state.value as? SessionState.Ready)?.server?.isAtLeast(HAND_OVER_VERSION) == true

    suspend fun toggleShuffle() {
        selectedSource()?.let { transport.toggleShuffle(it) }
    }

    suspend fun toggleAutoplay() {
        selectedSource()?.let { transport.toggleAutoplay(it) }
    }

    suspend fun cycleRepeat() {
        selectedSource()?.let { transport.cycleRepeat(it) }
    }

    suspend fun setSpeed(speed: Double) {
        selectedSource()?.transportQueue?.let { queues.setSpeed(it.queueId, speed) }
    }

    /* A follower's own timer would still stop the whole group, so it goes first. */
    suspend fun setSleepTimer(timer: SleepTimer) {
        val leader = selectedSource()?.leader ?: return
        val holder = sleepTimerHolder(leader, players.players.value)
        val heldByFollower = holder.playerId != leader.playerId
        if (heldByFollower) grouping.clearFollowersSleepTimer(leader.playerId, holder.playerId)
        if (!heldByFollower || timer != SleepTimer.Off) players.setSleepTimer(leader.playerId, timer)
    }

    /** On the selected speaker, or on the one with the id `on`. */
    suspend fun playMedia(uris: List<String>, option: PlayOption, startItem: String? = null, shuffled: Boolean = false, on: String? = null): Boolean {
        val chosen = (if (on == null) selected.value else player(on)) ?: return false
        val all = players.players.value
        val player = all.firstOrNull { it.playerId == chosen.playerId } ?: chosen
        if (!player.available) return false
        val queueId = groupLeaderOf(player, all).playerId
        val play = suspend { queues.playMedia(queueId, uris, option, startItem, shuffled) }
        if (option == PlayOption.NEXT || option == PlayOption.ADD) play() else asks.send(queueId, AskedMusic.Media(uris, option, startItem, shuffled), isStarting(queueId)) {
            asked(player)
            play()
        }
        return true
    }

    /* A list no server item stands for, played as the server plays a playlist from one of its tracks: what comes before
       the track is left out, unless the queue shuffles, where it joins the rest. The server ignores `start_item` in a
       list of tracks except to keep the first one first when it shuffles. An endless mix takes its shuffle with it. */
    suspend fun playFrom(uris: List<String>, start: String, on: String? = null): Boolean {
        val queue = (if (on == null) selected.value else player(on))?.let { queues.queues.value[groupLeaderOf(it, players.players.value).playerId] }
        val before = uris.takeWhile { it != start }
        val onwards = uris.drop(before.size)
        val shuffles = queue != null && queue.shuffleEnabled && !queue.isDynamic
        return playMedia(if (shuffles) onwards + before else onwards, PlayOption.REPLACE, startItem = start, on = on)
    }

    /* A track, episode or chapter chosen on the page of an item: the rest of that page plays after it. The tracks of an
       artist's page are no list the server knows, so they are sent as `listed` has them. */
    suspend fun playOnPage(page: MediaType, pageUri: String, start: String, on: String? = null, listed: suspend () -> List<String>): Boolean =
        if (page == MediaType.ARTIST) playFrom(listed(), start, on) else playMedia(listOf(pageUri), PlayOption.REPLACE, startItem = start, on = on)

    suspend fun play(queueItemId: String) {
        val queueId = activeQueueId() ?: return
        asks.send(queueId, AskedMusic.QueueItem(queueItemId), isStarting(queueId)) {
            asked(selected.value)
            queues.playIndex(queueId, queueItemId)
        }
    }

    suspend fun playNext(queueItemId: String) {
        activeQueueId()?.let { queues.moveItem(it, queueItemId, 0) }
    }

    suspend fun move(queueItemId: String, shift: Int) {
        activeQueueId()?.let { queues.moveItem(it, queueItemId, shift) }
    }

    suspend fun moveToEnd(queueItemId: String) {
        activeQueueId()?.let { queues.moveToEnd(it, queueItemId) }
    }

    suspend fun remove(queueItemId: String) {
        activeQueueId()?.let { queues.deleteItem(it, queueItemId) }
    }

    suspend fun clearQueue() {
        activeQueueId()?.let { queues.clear(it) }
    }

    /** False when there is no queue to save. */
    suspend fun saveQueue(name: String): Boolean {
        queues.saveAsPlaylist(activeQueueId() ?: return false, name)
        return true
    }

    suspend fun changeVolume(playerId: String, delta: Int) {
        if (selected.value == null) return
        val level = player(playerId)?.volumeLevel ?: return
        players.setVolume(playerId, level + delta)
    }

    suspend fun stepGroupVolume(up: Boolean) {
        val shown = group.value?.takeIf { it.volume != null } ?: return
        players.stepGroupVolume(shown.leader.playerId, up)
    }

    suspend fun stepVolume(target: VolumeTarget, up: Boolean) =
        if (target.grouped) players.stepGroupVolume(target.playerId, up) else players.stepVolume(target.playerId, up)

    suspend fun setMuted(target: VolumeTarget, muted: Boolean) =
        if (target.grouped) players.setGroupMuted(target.playerId, muted) else players.setMuted(target.playerId, muted)

    /** By a slider or a remote's arrows on what the volume keys change, by their rules: louder unmutes first. */
    suspend fun moveVolume(target: VolumeTarget, by: Int) = when {
        by == 0 -> Unit
        by > 0 && target.muted && target.canMute -> setMuted(target, false)
        target.grouped -> repeat(stepsFor(target.level, by)) { stepVolume(target, up = by > 0) }
        else -> changeVolume(target.playerId, by)
    }

    suspend fun toggleMuted(target: VolumeTarget) {
        if (target.canMute) setMuted(target, !target.muted)
    }

    suspend fun toggleMuted(playerId: String) {
        if (selected.value == null) return
        val player = player(playerId) ?: return
        mutes.send(playerId, player.volumeMuted ?: false, Boolean::not) { players.setMuted(playerId, it) }
    }

    /** `leaderId` and `choice` are what the pressed row showed: a press on a row that has changed since does nothing.
     *  Returns once the group shows the change; throws when the server refuses it or it does not show in time. */
    suspend fun toggleGroup(leaderId: String, choice: GroupChoice) {
        val playerId = choice.player.playerId
        val join = when (choice.membership) {
            Membership.OUT -> true
            Membership.IN -> false
            else -> return
        }
        val now = group.value?.takeIf { it.leader.playerId == leaderId } ?: return
        if (now.choices.none { it.player.playerId == playerId && it.membership == choice.membership }) return
        grouping.change(leaderId, playerId, join)
    }

    /* Just after signing in or reconnecting the queues can still be on their way: the move waits for the one
       that plays rather than being dropped, and fails as a refused transfer would if it never comes. */
    suspend fun moveQueueTo(playerId: String) {
        if (speakers.value.none { it.playerId == playerId && it.available }) return
        val move = moves.updateAndGet { it + 1 }
        val wait = withTimeoutOrNull(queueWait) {
            combine(selected, players.players, queues.queues, moves) { _, _, _, latest -> QueueWait(latest != move, activeQueueId()) }
                .first { it.superseded || it.queueId != null }
        } ?: throw MaException(errorCode = QUEUE_EMPTY, details = "no queue to move")
        val source = wait.queueId?.takeUnless { wait.superseded } ?: return
        asked(player(playerId))
        if (source != playerId) queues.transfer(source, playerId)
        select(playerId)
    }

    private data class QueueWait(val superseded: Boolean, val queueId: String?)

    private fun player(playerId: String) = players.players.value.firstOrNull { it.playerId == playerId }

    private fun selectedSource(): PlaybackSource? {
        val chosen = selected.value ?: return null
        val all = players.players.value
        return sourceOf(all.firstOrNull { it.playerId == chosen.playerId } ?: chosen, all, queues.queues.value)
    }

    private fun ownSource(): PlaybackSource? = ownPlayerId.value?.let(::sourceOf)

    private fun sourceOf(playerId: String): PlaybackSource? {
        val all = players.players.value
        return all.firstOrNull { it.playerId == playerId }?.let { sourceOf(it, all, queues.queues.value) }
    }

    private suspend inline fun onOwn(action: (PlaybackSource) -> Unit) {
        ownSource()?.let(action)
    }

    private fun isStarting(queueId: String) = queues.queues.value[queueId]?.isStarting == true

    private fun activeQueueId() = selectedSource()?.activeQueue?.queueId
}
