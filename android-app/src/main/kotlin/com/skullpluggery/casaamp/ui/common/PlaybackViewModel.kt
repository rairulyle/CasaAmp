package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.car.CarConnected
import com.skullpluggery.casaamp.core.car.CarAsk
import com.skullpluggery.casaamp.core.car.CarPlayback
import com.skullpluggery.casaamp.core.car.CarTrouble
import com.skullpluggery.casaamp.core.audio.PathFixes
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.library.EmptyItems
import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.library.KnownListened
import com.skullpluggery.casaamp.core.library.KnownMembers
import com.skullpluggery.casaamp.core.library.LibraryMembers
import com.skullpluggery.casaamp.core.library.LibraryRepository
import com.skullpluggery.casaamp.core.library.LikeOutcome
import com.skullpluggery.casaamp.core.library.Likes
import com.skullpluggery.casaamp.core.library.ListenedLog
import com.skullpluggery.casaamp.core.library.PlayedMark
import com.skullpluggery.casaamp.core.library.PlayingLike
import com.skullpluggery.casaamp.core.library.PlayingLikes
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlayOption
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.AskedMusic
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.QueueList
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SleepTimer
import com.skullpluggery.casaamp.core.playback.SpeakerGroup
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.playback.StopReach
import com.skullpluggery.casaamp.core.playback.Stopped
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.core.playback.endlessMixOf
import com.skullpluggery.casaamp.core.playback.ownSpeakerName
import com.skullpluggery.casaamp.core.playback.speakerNameOf
import com.skullpluggery.casaamp.core.players.ChannelSetting
import com.skullpluggery.casaamp.core.players.CrossfadeLength
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.core.players.SoundSettings
import com.skullpluggery.casaamp.core.players.SettingsOffer
import com.skullpluggery.casaamp.core.players.SpeakerSettings
import com.skullpluggery.casaamp.core.providers.PlaylistMaker
import com.skullpluggery.casaamp.core.queues.START_GRACE_SECONDS
import com.skullpluggery.casaamp.core.tags.PlayTag
import com.skullpluggery.casaamp.core.tags.TagTaps
import com.skullpluggery.casaamp.core.tags.TapOutcome
import com.skullpluggery.casaamp.core.tags.TapResult
import com.skullpluggery.casaamp.playback.LocalSpeaker
import com.skullpluggery.casaamp.playback.LocalSpeakerStatus
import com.skullpluggery.casaamp.playback.playbackLog
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val messageDuration = 4.seconds
private val stepsOver = 500.milliseconds

enum class MessageTone { Error, Info }

/* `name` goes in the text. */
data class PlaybackMessage(@StringRes val text: Int, val tone: MessageTone, val name: String? = null)

@Composable
internal fun textOf(message: PlaybackMessage): String =
    if (message.name == null) stringResource(message.text) else stringResource(message.text, message.name)

@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<AskedMusic?>.settled(): Flow<AskedMusic?> = transformLatest { asked ->
    if (asked != null) delay(START_GRACE_SECONDS.seconds)
    emit(asked)
}

private val starting = PlaybackMessage(R.string.playback_starting, MessageTone.Info)

/* A track that is itself shown as starting needs no word beside it, nor does one that will be in the same moment. */
internal fun messageOf(last: PlaybackMessage?, awaited: AskedMusic?, now: NowPlaying?): PlaybackMessage? =
    last ?: starting.takeIf { awaited != null && !(now != null && now.hasTrack && (now.showsStarting || now.isStarting && !now.isPlaying)) }

/* `connecting` is while it is still open which speaker is selected: the list is on its way, or this device's own player. */
internal fun playMediaMessage(started: Boolean, connecting: Boolean, @StringRes done: Int?): PlaybackMessage? = when {
    !started && connecting -> PlaybackMessage(R.string.playback_still_connecting, MessageTone.Error)
    !started -> PlaybackMessage(R.string.playback_pick_speaker, MessageTone.Error)
    done != null -> PlaybackMessage(done, MessageTone.Info)
    else -> null
}

internal fun failureMessage(error: Exception): PlaybackMessage = PlaybackMessage(
    text = when {
        error is NoReplyException -> R.string.playback_no_reply
        error is NotConnectedException -> R.string.playback_not_connected
        error is MaException && error.isPermissionDenied -> R.string.playback_not_allowed
        else -> R.string.playback_failed
    },
    tone = MessageTone.Error,
)

/* Null for an outcome without a word: the tap only opened the app. */
internal fun tapMessage(outcome: TapOutcome?): PlaybackMessage? = when (outcome?.result) {
    null -> null
    TapResult.PLAYING, TapResult.RESUMED, TapResult.KEPT -> PlaybackMessage(R.string.tag_playing_on, MessageTone.Info, outcome.speaker)
    TapResult.MOVED -> PlaybackMessage(R.string.tag_moved_to, MessageTone.Info, outcome.speaker)
    TapResult.NOTHING_TO_RESUME -> PlaybackMessage(R.string.tag_nothing_to_resume, MessageTone.Info, outcome.speaker)
    TapResult.SPEAKER_MISSING -> PlaybackMessage(R.string.tag_speaker_missing, MessageTone.Error)
    TapResult.NO_SPEAKER -> PlaybackMessage(R.string.playback_pick_speaker, MessageTone.Error)
    TapResult.UNREADABLE -> PlaybackMessage(R.string.tag_unreadable, MessageTone.Error)
}

@StringRes
internal fun stopLabel(reach: StopReach?): Int = if (reach == StopReach.GROUP) R.string.action_stop_group else R.string.action_stop

internal fun stoppedMessage(stopped: Stopped): PlaybackMessage = PlaybackMessage(
    text = if (stopped.reach == StopReach.GROUP) R.string.playback_stopped_group else R.string.playback_stopped,
    tone = MessageTone.Info,
    name = stopped.name,
)

/* What an assistant or a car asked for and did not get, as this app says it. */
internal fun troubleMessage(trouble: CarTrouble): PlaybackMessage = PlaybackMessage(
    text = when (trouble) {
        CarTrouble.SIGNED_OUT -> R.string.playback_sign_in
        CarTrouble.NOT_CONNECTED -> R.string.playback_not_connected
        CarTrouble.LOCAL_NETWORK_WANTED -> R.string.local_network_wanted
        CarTrouble.NOT_ON_THIS_DEVICE -> R.string.playback_not_here
        CarTrouble.PLAYS_WITH_OTHERS -> R.string.playback_with_others
        CarTrouble.PAUSED_WITH_OTHERS -> R.string.car_paused_with_others
        CarTrouble.NOTHING_FOUND -> R.string.car_nothing_found
        CarTrouble.FAILED -> R.string.playback_failed
    },
    tone = MessageTone.Error,
)

private val fixNotAllowed = PlaybackMessage(R.string.audio_fix_not_allowed, MessageTone.Error)

internal fun fixFailureMessage(error: Exception): PlaybackMessage =
    if (error is MaException && error.isPermissionDenied) fixNotAllowed else failureMessage(error)

internal fun libraryFailureMessage(error: Exception): PlaybackMessage =
    if (error is MaException && error.isPermissionDenied) PlaybackMessage(R.string.library_not_allowed, MessageTone.Error) else failureMessage(error)

private val saidByNotice = setOf(R.string.playback_not_connected, R.string.playback_still_connecting, R.string.local_network_wanted)

/* The message on the screen itself. An open panel dims the screen and shows the message in its place; while the
   connection's notice shows, it already says what some messages would. */
internal fun shownMessage(message: PlaybackMessage?, noticeShown: Boolean, panelOpen: Boolean): PlaybackMessage? =
    message?.takeUnless { panelOpen || (noticeShown && it.text in saidByNotice) }

/* Null while it is not known yet whether there is one. */
@StringRes
internal fun noSpeakerMessage(loaded: Boolean, listed: List<Player>, waitingForOwn: Boolean): Int? = when {
    !loaded || waitingForOwn -> null
    listed.isEmpty() -> R.string.mini_no_speakers
    listed.any { it.available } -> R.string.mini_speaker_not_here
    else -> R.string.mini_no_speaker_available
}

/* `played` hears of a play only once the speaker took it: not when there was no speaker to start, nor when the
   command threw. Resume and the media keys never come through here. */
internal suspend fun startPlay(
    option: PlayOption,
    @StringRes done: Int?,
    connecting: () -> Boolean,
    play: suspend () -> Boolean,
    show: (PlaybackMessage) -> Unit,
    played: (PlayOption) -> Unit,
) {
    val started = play()
    playMediaMessage(started, connecting(), done)?.let(show)
    if (started) played(option)
}

private val playLog = playbackLog("Play")

/* The two lines that tell in a report how long the server took. An error's own text can name what was asked for. */
internal suspend fun logged(option: PlayOption, log: (String) -> Unit, time: TimeSource = TimeSource.Monotonic, play: suspend () -> Boolean): Boolean {
    val start = time.markNow()
    val took = { "${option.wire} after ${start.elapsedNow().inWholeMilliseconds} ms" }
    log("asked: ${option.wire}")
    return try {
        play().also { sent -> log(if (sent) "answered: ${took()}" else "no speaker: ${option.wire}") }
    } catch (e: Exception) {
        log("failed: ${took()}, ${e::class.simpleName}${(e as? MaException)?.let { " ${it.errorCode}" }.orEmpty()}")
        throw e
    }
}

data class ThisTvRow(val name: String, @StringRes val status: Int)

/* This TV's own row stands in for its listed row whenever that one cannot be used and the local
   speaker knows why, so the reason shows instead of a plain "Unavailable". A player the owner
   disabled on the server gets no row at all. */
internal fun thisTvRow(rows: List<SpeakerRow>, status: LocalSpeakerStatus, name: String, disabled: Boolean = false): ThisTvRow? {
    val listed = rows.firstOrNull { it.isOwn }?.player
    return when {
        disabled -> null
        listed?.available == true -> null
        status is LocalSpeakerStatus.Unavailable -> ThisTvRow(ownSpeakerName(listed?.name, stored = name), status.reason)
        listed != null -> null
        status is LocalSpeakerStatus.Connecting || status is LocalSpeakerStatus.Ready -> ThisTvRow(name, R.string.speakers_connecting)
        else -> null
    }
}

internal fun speakersBeside(rows: List<SpeakerRow>, thisTv: ThisTvRow?): List<SpeakerRow> =
    if (thisTv == null) rows else rows.filterNot { it.isOwn }

/* This device's row says that it is silent rather than whom it plays with. */
internal fun List<SpeakerRow>.withSilence(silentHere: Boolean): List<SpeakerRow> =
    if (silentHere) map { if (it.isOwn) it.copy(status = SpeakerStatus.SilentHere) else it } else this

internal fun SpeakerGroup.withSilence(silentHere: Boolean): SpeakerGroup =
    if (silentHere) copy(choices = choices.map { if (it.isOwn) it.copy(status = SpeakerStatus.SilentHere) else it }) else this

/* The speaker whose settings are open. `channels` is null until they are read, and where the server offers no choice. */
data class OpenSpeakerSettings(
    val playerId: String,
    val channels: ChannelSetting? = null,
    val sound: SoundSettings? = null,
    val crossfades: Boolean? = null,
)

data class SpeakersView(val rows: List<SpeakerRow>, val thisTv: ThisTvRow?)

class PlaybackViewModel(
    private val speaker: SelectedSpeaker,
    private val localSpeaker: LocalSpeaker,
    private val pathFixes: PathFixes,
    private val likes: Likes,
    private val playingLikes: PlayingLikes,
    private val library: LibraryRepository,
    private val speakerSettings: SpeakerSettings,
    private val tags: TagTaps,
    private val asked: CarPlayback,
    private val car: CarConnected,
    private val listenedLog: ListenedLog,
    private val members: LibraryMembers,
) : ViewModel() {
    val knownLikes: StateFlow<KnownLikes> = likes.known
    val playingLike: StateFlow<PlayingLike?> = playingLikes.current
    val playingNow: StateFlow<PlayingNow?> = speaker.playingNow
    val nowPlaying: StateFlow<NowPlaying?> = speaker.nowPlaying
    val volumeTarget: StateFlow<VolumeTarget?> = speaker.volumeTarget
    val backgroundArt: StateFlow<String?> = speaker.nowPlaying
        .map { it?.takeIf { playing -> playing.hasTrack }?.artUrl(ArtSize.S80) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val selected: StateFlow<Player?> = speaker.selected
    val sleepTimer: StateFlow<SleepTimer> = speaker.sleepTimer
    val canStopAtEnd: StateFlow<Boolean> = speaker.canStopAtEnd
    private val silentHere: StateFlow<Boolean> =
        combine(localSpeaker.silent, speaker.ownNowPlaying) { silent, now -> silent && now?.isPlaying == true }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /* The music that shows is also this device's, and is not heard here. */
    val shownIsSilentHere: StateFlow<Boolean> = combine(silentHere, speaker.selectedPlaysHere, Boolean::and)
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val speakers: StateFlow<SpeakersView> =
        combine(speaker.speakerRows, localSpeaker.status, localSpeaker.name, speaker.ownDisabled, silentHere) { rows, status, name, disabled, silent ->
            val thisTv = thisTvRow(rows, status, name, disabled)
            SpeakersView(speakersBeside(rows, thisTv).withSilence(silent), thisTv)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SpeakersView(speaker.speakerRows.value, null))
    val speakersLoaded: StateFlow<Boolean> = speaker.speakersLoaded
    val speakerGroup: StateFlow<SpeakerGroup?> = combine(speaker.group, silentHere) { group, silent -> group?.withSilence(silent) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val queueList: StateFlow<QueueList?> = speaker.queueList

    val noSpeakerMessage: StateFlow<Int?> =
        combine(speaker.speakersLoaded, speaker.speakers, speaker.waitingForOwn) { loaded, listed, waiting ->
            noSpeakerMessage(loaded, listed, waiting)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _message = MutableStateFlow<PlaybackMessage?>(null)
    /* What was asked for here and is not heard yet: the button that asked shows it at once, everything else after a while. */
    val awaitedMusic: StateFlow<AskedMusic?> = speaker.askedMusic
    val message: StateFlow<PlaybackMessage?> = combine(_message, awaitedMusic.settled(), speaker.nowPlaying, ::messageOf)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var messageTimer: Job? = null

    /* Every message as it comes, also one that says the same as the one before. */
    private val _messageShown = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val messageShown: SharedFlow<Unit> = _messageShown.asSharedFlow()

    /* How each play the user asked for here was started, once the speaker accepted it. */
    private val _played = MutableSharedFlow<PlayOption>(extraBufferCapacity = 1)
    val played: SharedFlow<PlayOption> = _played.asSharedFlow()
    private var tap: Job? = null

    init {
        viewModelScope.launch { asked.troubles.collect { show(troubleMessage(it)) } }
        viewModelScope.launch { speaker.stoppedEarly.collect { show(PlaybackMessage(R.string.playback_stopped_early, MessageTone.Error, it)) } }
        viewModelScope.launch { localSpeaker.stopMessages.collect { show(PlaybackMessage(it, MessageTone.Error)) } }
        viewModelScope.launch {
            tags.tapped.collect { tag ->
                tap?.cancel()
                tap = attempt(::failureMessage) { act(tag) }
            }
        }
    }

    private suspend fun act(tag: PlayTag?) {
        val outcome = tags.act(tag)
        tapMessage(outcome)?.let(::show)
        if (outcome?.result == TapResult.PLAYING) _played.tryEmit(PlayOption.REPLACE)
    }

    /* What an assistant asks for: it plays on this device, not on the speaker that is selected here. */
    fun start(ask: CarAsk.Spoken) = asked.start(ask, alone = car.connected.value)

    fun position(of: PlayingNow?): Double = speaker.position(of)

    fun watchQueue(watching: Boolean) = speaker.watchQueue(watching)

    fun loadMoreQueue() = speaker.loadMoreQueue()

    fun retryQueue() = speaker.retryQueue()

    fun select(playerId: String) = speaker.select(playerId)

    fun retryThisTv() = localSpeaker.checkConnection()

    fun act(block: suspend SelectedSpeaker.() -> Unit) = attempt(::failureMessage) { speaker.block() }

    fun stop(playerId: String) = attempt(::failureMessage) { speaker.stopSpeaker(playerId)?.let { show(stoppedMessage(it)) } }

    fun fix(fix: PathFix.Server) {
        if (!fix.allowed) return show(fixNotAllowed)
        attempt(::fixFailureMessage) {
            pathFixes.apply(fix)
            if (fix.setting == ServerSetting.CROSSFADE) show(PlaybackMessage(R.string.audio_fix_next_track, MessageTone.Info))
        }
    }

    val speakerSettingsOffer: StateFlow<SettingsOffer> =
        speakerSettings.offer.stateIn(viewModelScope, SharingStarted.Eagerly, SettingsOffer(speakerSettings.offered.value))
    private val _openSpeakerSettings = MutableStateFlow<OpenSpeakerSettings?>(null)
    val openSpeakerSettings: StateFlow<OpenSpeakerSettings?> =
        combine(_openSpeakerSettings, speakerSettings.crossfades) { open, crossfades -> open?.copy(crossfades = crossfades[open.playerId]) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var lengthSaving: Job? = null

    fun openSpeakerSettings(playerId: String) {
        _openSpeakerSettings.value = OpenSpeakerSettings(playerId)
        if (speakerSettings.offered.value) attempt(::fixFailureMessage) { showChannels(playerId, speakerSettings.outputChannels(playerId)) }
        readSound(playerId)
    }

    private fun readSound(playerId: String) = attempt(::fixFailureMessage) { showSound(playerId, speakerSettings.sound(playerId)) }

    fun closeSpeakerSettings() {
        _openSpeakerSettings.value = null
    }

    /** False when the name is not accepted. */
    fun renameSpeaker(playerId: String, name: String): Boolean {
        if (speakerNameOf(name) == null) return false
        attempt(::fixFailureMessage) { speakerSettings.rename(playerId, name) }
        return true
    }

    fun setOutputChannels(playerId: String, channels: OutputChannels) =
        attempt(::fixFailureMessage) { showChannels(playerId, speakerSettings.setOutputChannels(playerId, channels)) }

    fun setNormalization(playerId: String, on: Boolean) =
        attempt(::fixFailureMessage) { showSound(playerId, speakerSettings.setNormalization(playerId, on)) }

    fun setCrossfade(playerId: String, on: Boolean) = attempt(::fixFailureMessage) { speakerSettings.setCrossfade(playerId, on) }

    /* Shown at once, and sent once the steps are over. */
    fun stepCrossfadeLength(playerId: String, longer: Boolean) {
        val sound = _openSpeakerSettings.value?.takeIf { it.playerId == playerId }?.sound ?: return
        val length = (sound.crossfade as? CrossfadeLength.Fixed)?.stepped(longer) ?: return
        showSound(playerId, sound.copy(crossfade = length))
        lengthSaving?.cancel()
        lengthSaving = attempt({ error -> fixFailureMessage(error).also { readSound(playerId) } }) {
            delay(stepsOver)
            speakerSettings.setCrossfadeSeconds(length.seconds)
        }
    }

    private fun showSound(playerId: String, sound: SoundSettings?) =
        _openSpeakerSettings.update { if (it?.playerId == playerId) it.copy(sound = sound) else it }

    private fun showChannels(playerId: String, channels: ChannelSetting?) =
        _openSpeakerSettings.update { if (it?.playerId == playerId) it.copy(channels = channels) else it }

    fun toggleLike(item: MediaItem) = rate(item) { likes.toggle(item) }

    fun togglePlayingLike(shown: PlayingLike) = rate { playingLikes.toggle(shown) }

    fun toggleDislike(item: MediaItem) = rate { likes.toggleDislike(item) }

    private fun rate(item: MediaItem? = null, change: suspend () -> LikeOutcome) = attempt(::libraryFailureMessage) {
        when (val outcome = change()) {
            LikeOutcome.Done -> Unit
            LikeOutcome.AddedToLibrary -> {
                item?.let { members.changed(it, stored = null, added = true) }
                show(PlaybackMessage(R.string.playback_liked_and_added, MessageTone.Info))
            }
            LikeOutcome.LikedStation -> show(PlaybackMessage(R.string.playback_liked_station, MessageTone.Info))
            is LikeOutcome.WouldDislike -> show(PlaybackMessage(R.string.playback_would_dislike, MessageTone.Info, outcome.service))
        }
    }

    val knownListened: StateFlow<KnownListened> = listenedLog.known

    fun mark(item: MediaItem, mark: PlayedMark) = attempt(::libraryFailureMessage) { listenedLog.mark(item, mark) }

    val emptyItems: StateFlow<EmptyItems> = library.emptyItems.stateIn(viewModelScope, SharingStarted.Eagerly, EmptyItems())

    suspend fun checkEmpty(item: MediaItem) = library.checkEmpty(item)

    /* What the server knows of an item now: who likes it, and whether the library has it. */
    suspend fun refreshLike(item: MediaItem) {
        likes.refresh(item)
        members.refresh(item)
    }

    val libraryMembers: StateFlow<KnownMembers> = members.known

    fun addToLibrary(item: MediaItem) = attempt(::libraryFailureMessage) {
        members.add(item)
        show(PlaybackMessage(R.string.playback_added_to_library, MessageTone.Info))
    }

    fun removeFromLibrary(item: MediaItem) = attempt(::libraryFailureMessage) {
        members.remove(item)
        likes.refresh(item)
        show(PlaybackMessage(R.string.playback_removed_from_library, MessageTone.Info))
    }

    private var saving: Job? = null

    /* Each save makes a playlist of its own, also under a name that is taken. */
    fun saveQueue(name: String) {
        if (saving?.isActive == true) return
        saving = attempt(::libraryFailureMessage) {
            if (speaker.saveQueue(name)) show(PlaybackMessage(R.string.queue_saving, MessageTone.Info))
        }
    }

    val playlists = PlaylistChoice(editable = { attempt { library.editablePlaylists() } }) { track, playlist ->
        attempt(::libraryFailureMessage) {
            library.addToPlaylist(playlist, track)
            show(PlaybackMessage(R.string.playback_adding_to_playlist, MessageTone.Info, playlist.name))
        }
    }

    private var creating: Job? = null

    /* `onDone` hears whether the server took the name. */
    fun createPlaylist(name: String, on: PlaylistMaker, track: MediaItem, onDone: (made: Boolean) -> Unit) {
        if (creating?.isActive == true) return
        creating = attempt(::libraryFailureMessage) {
            val playlist = library.createPlaylist(name, on)
            onDone(playlist != null)
            if (playlist == null) return@attempt
            members.changed(playlist, playlist, added = true)
            library.addToPlaylist(playlist, track)
            show(PlaybackMessage(R.string.playlist_created, MessageTone.Info, playlist.name))
        }
    }

    private fun attempt(failure: (Exception) -> PlaybackMessage, block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (error: MaException) {
            show(failure(error))
        } catch (error: NotConnectedException) {
            show(failure(error))
        }
    }

    fun playMedia(uris: List<String>, option: PlayOption, startItem: String? = null, shuffled: Boolean = false, @StringRes done: Int? = null) =
        start(option, done) { playMedia(uris, option, startItem, shuffled) }

    fun playOnPage(page: MediaType, pageUri: String, start: String, listed: () -> List<String> = { emptyList() }) =
        start(PlayOption.REPLACE) { playOnPage(page, pageUri, start) { listed() } }

    private fun start(option: PlayOption, @StringRes done: Int? = null, play: suspend SelectedSpeaker.() -> Boolean) = act {
        startPlay(
            option = option,
            done = done,
            connecting = { !speakersLoaded.value || waitingForOwn.value },
            play = { logged(option, log = { playLog.i(it) }) { play() } },
            show = ::show,
            played = { _played.tryEmit(it) },
        )
    }

    fun startMix(itemUri: String) = playMedia(listOf(endlessMixOf(itemUri)), PlayOption.REPLACE)

    private fun show(message: PlaybackMessage) {
        messageTimer?.cancel()
        _message.value = message
        _messageShown.tryEmit(Unit)
        messageTimer = viewModelScope.launch {
            delay(messageDuration)
            _message.value = null
        }
    }
}
