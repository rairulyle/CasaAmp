/*
 * Contains parts adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music),
 * licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026.
 */
package com.skullpluggery.casaamp.playback

import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.skullpluggery.casaamp.core.car.CarNode
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.playback.NORMAL_SPEED
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SystemControls
import com.skullpluggery.casaamp.core.playback.VolumeKey
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.core.playback.skipSeconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration

private const val MS_PER_SECOND = 1000L

private val transportCommands = setOf(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_METADATA)
private val queueCommands = setOf(
    Player.COMMAND_SEEK_TO_NEXT,
    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
    Player.COMMAND_SEEK_TO_PREVIOUS,
    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
)
private val seekCommands = setOf(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SEEK_BACK)

data class SessionTrack(val id: String, val title: String, val artist: String, val artworkUrl: String?, val durationMs: Long?)

data class SessionPlayerState(val playbackState: Int, val playWhenReady: Boolean, val track: SessionTrack?, val commands: Set<Int>)

private val idle = SessionPlayerState(Player.STATE_IDLE, playWhenReady = false, track = null, commands = emptySet())

/* media3 drops the service out of the foreground as soon as the player goes idle or paused, and a
   background app cannot get it back. So the session plays while this TV's audio plays, whatever the
   control connection says, and a blank between tracks or during a reconnect keeps the last track for
   the speaker's grace period. */
fun sessionPlayerStateOf(
    nowPlaying: NowPlaying?,
    previous: SessionPlayerState? = null,
    msSinceBlank: Long = 0,
    localPlaying: Boolean = false,
): SessionPlayerState {
    if (nowPlaying == null || !nowPlaying.speakerAvailable || (!nowPlaying.hasTrack && !nowPlaying.hasQueue)) {
        return previous?.takeIf { it.track != null && (localPlaying || msSinceBlank < STOPPED_GRACE_MS) }
            ?.copy(playWhenReady = localPlaying)
            ?: idle
    }
    val track = SessionTrack(
        /* Without the chapter, which begins without a change of item. */
        id = listOf(nowPlaying.title, nowPlaying.artist, nowPlaying.album).joinToString("\n"),
        title = nowPlaying.title,
        artist = nowPlaying.subtitle,
        artworkUrl = nowPlaying.artUrl(ArtSize.S512),
        durationMs = nowPlaying.duration?.takeIf { it > 0 }?.let { it * MS_PER_SECOND },
    )
    val commands = transportCommands +
        (if (nowPlaying.hasQueue) queueCommands else emptySet()) +
        (if (nowPlaying.canSeek) seekCommands else emptySet())
    return SessionPlayerState(Player.STATE_READY, nowPlaying.isPlaying || localPlaying, track, commands)
}

/* What was chosen outside the app, in a car mostly, shows at once and as buffering until it is heard: the system allows this
   service in the foreground only for a moment after the press. A line of the lyrics takes the artist's place. */
internal fun SessionPlayerState.asAsked(asked: Boolean, starting: CarNode.Play?, line: String?): SessionPlayerState {
    if (asked && !playWhenReady) {
        val shown = starting?.let { SessionTrack(id = listOf(it.title, it.byline).joinToString("\n"), title = it.title, artist = it.byline, artworkUrl = null, durationMs = null) } ?: track ?: return this
        return SessionPlayerState(Player.STATE_BUFFERING, playWhenReady = true, shown, if (shown == track) commands else transportCommands)
    }
    val sung = track?.takeIf { line != null } ?: return this
    return copy(track = sung.copy(title = listOf(sung.title, sung.artist).filter { it.isNotEmpty() }.joinToString(DETAIL_SEPARATOR), artist = line.orEmpty()))
}

/* Everyone who holds the session reads this: the server's own address must not be in it. */
internal fun metadataOf(track: SessionTrack, pictureOf: (String) -> Uri): MediaMetadata = MediaMetadata.Builder()
    .setTitle(track.title)
    .setArtist(track.artist)
    .setArtworkUri(track.artworkUrl?.let(pictureOf))
    .build()

private const val LOUDEST = 100
private const val DRAG_SETTLED_MS = 150L
private val volumeCommands = setOf(Player.COMMAND_GET_DEVICE_VOLUME, Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS, Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)
private val elsewhere = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMaxVolume(LOUDEST).build()

/* Null where the volume is the device's own: beside a car, which has its own, and while this device plays something
   else than what is selected. */
internal fun remoteVolumeOf(target: VolumeTarget?, playsHere: Boolean, selectedPlaysHere: Boolean, inCar: Boolean): VolumeTarget? =
    target.takeUnless { inCar || (playsHere && !selectedPlaysHere) }

/* With no volume to tell of, another speaker is elsewhere all the same: the system would name this device as the output. */
@OptIn(UnstableApi::class)
internal fun SimpleBasePlayer.State.withVolumeOf(target: VolumeTarget?, isOther: Boolean = false): SimpleBasePlayer.State = if (target == null) {
    if (isOther) buildUpon().setDeviceInfo(elsewhere).build() else this
} else buildUpon()
    .setAvailableCommands(availableCommands.buildUpon().addAll(*volumeCommands.toIntArray()).build())
    .setDeviceInfo(elsewhere)
    .setDeviceVolume(target.level)
    .setIsDeviceMuted(target.muted)
    .build()

private const val PREVIOUS_UID = "previous"
private const val NEXT_UID = "next"

/* Mirrors what `controls` are for, this device's own player in Music Assistant or another speaker, and sends its commands there. The queue lives on the
   server, so next and previous need neighbours to step to: placeholders stand on either side of the
   current track, and the step itself goes to the server. Controllers outside the app get no timeline
   command, so they never see the placeholders. */
@OptIn(UnstableApi::class)
class MaSessionPlayer(
    private val speaker: SelectedSpeaker,
    private val controls: SystemControls,
    private val localPlaying: StateFlow<Boolean>,
    private val appScope: CoroutineScope,
    private val mainScope: CoroutineScope,
    private val asked: StateFlow<Boolean>,
    private val starting: StateFlow<CarNode.Play?>,
    private val line: StateFlow<String?>,
    /* False where the play is left to this player: nothing was chosen, and there is no car to look after the speakers for. */
    private val startAsked: (MediaItem?) -> Boolean,
    private val pauseAsked: () -> Boolean,
    private val pictureOf: (String) -> Uri,
    private val remoteVolume: StateFlow<VolumeTarget?>,
    private val volumeKeys: VolumeKeys,
    private val uptime: () -> Long = SystemClock::uptimeMillis,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private var shown: SessionPlayerState? = null
    private var shownOther = false

    /* Chosen, and played on the next play. */
    private var chosen: MediaItem? = null
    private var blankSince: Long? = null
    private var blankExpiry: Job? = null
    private val moving = Mutex()
    private var volumesAsked = 0

    init {
        mainScope.launch {
            combine(controls.current, localPlaying, asked, starting, line) { now, _, _, _, _ -> now }.collect { invalidateState() }
        }
        mainScope.launch { remoteVolume.collect { invalidateState() } }
    }

    override fun getState(): State = playing().withVolumeOf(remoteVolume.value, controls.current.value.isOther)

    private fun playing(): State {
        val controlled = controls.current.value
        val now = controlled.now
        val session = sessionState(now?.track, controlled.isOther).asAsked(asked.value, starting.value, line.value)
        val track = session.track
        val builder = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAll(*session.commands.toIntArray()).add(Player.COMMAND_SET_MEDIA_ITEM)
                .addIf(Player.COMMAND_PLAY_PAUSE, chosen != null).build())
            .setPlayWhenReady(session.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .setPlaybackState(if ((now?.track?.isStarting == true || controlled.isStale) && session.playbackState == Player.STATE_READY) Player.STATE_BUFFERING else session.playbackState)
            .setPlaybackParameters(PlaybackParameters((now?.track?.speed ?: NORMAL_SPEED).toFloat()))
            .setSeekForwardIncrementMs(skipSeconds * MS_PER_SECOND)
            .setSeekBackIncrementMs(skipSeconds * MS_PER_SECOND)
        if (track == null) return builder.build()
        val current = itemOf(track, seekable = Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM in session.commands)
        val steps = Player.COMMAND_SEEK_TO_NEXT in session.commands
        return builder
            .setPlaylist(if (steps) listOf(placeholder(PREVIOUS_UID), current, placeholder(NEXT_UID)) else listOf(current))
            .setCurrentMediaItemIndex(if (steps) 1 else 0)
            .setContentPositionMs { (controls.position(controlled) * MS_PER_SECOND).toLong() }
            .build()
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        chosen = mediaItems.firstOrNull()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val taken = if (playWhenReady) startAsked(chosen.also { chosen = null }) else pauseAsked()
        if (taken) return Futures.immediateVoidFuture()
        return send(SettableFuture.create()) { if (playWhenReady) controls.play() else controls.pause() }
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = when (seekCommand) {
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> send { controls.next() }
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> send { controls.previous() }
        Player.COMMAND_SEEK_FORWARD -> send { controls.skip(skipSeconds) }
        Player.COMMAND_SEEK_BACK -> send { controls.skip(-skipSeconds) }
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> send { controls.seek((positionMs / MS_PER_SECOND).toInt()) }
        else -> Futures.immediateVoidFuture()
    }

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> = press(VolumeKey.UP)

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> = press(VolumeKey.DOWN)

    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> {
        val target = remoteVolume.value?.takeIf { it.canMute } ?: return Futures.immediateVoidFuture()
        return send(SettableFuture.create()) { speaker.setMuted(target, muted) }
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
        val asked = ++volumesAsked
        return send(SettableFuture.create(), mainScope) {
            /* The system's slider tells of every level on its way, and a group, which moves by whole steps, would sway along. */
            delay(DRAG_SETTLED_MS)
            moving.withLock {
                val target = remoteVolume.value.takeIf { asked == volumesAsked } ?: return@withLock
                speaker.moveVolume(target, deviceVolume - target.level)
            }
        }
    }

    private fun press(key: VolumeKey): ListenableFuture<*> {
        val done = SettableFuture.create<Unit>()
        val taken = remoteVolume.value != null && volumeKeys.fromSystem(key, uptime()) { work -> send(done, mainScope, work) }
        if (!taken) done.set(Unit)
        return done
    }

    private val skipSeconds: Int get() = controls.current.value.now?.track.skipSeconds

    private fun sessionState(nowPlaying: NowPlaying?, isOther: Boolean): SessionPlayerState {
        if (isOther != shownOther) {
            shownOther = isOther
            shown = null
            blankSince = null
            blankExpiry?.cancel()
        }
        val now = SystemClock.elapsedRealtime()
        if (sessionPlayerStateOf(nowPlaying).track == null) {
            if (blankSince == null) {
                blankSince = now
                blankExpiry = mainScope.launch {
                    delay(STOPPED_GRACE_MS)
                    invalidateState()
                }
            }
        } else {
            blankSince = null
            blankExpiry?.cancel()
        }
        return sessionPlayerStateOf(nowPlaying, shown, blankSince?.let { now - it } ?: 0, !isOther && localPlaying.value).also { shown = it }
    }

    private fun send(done: SettableFuture<Unit>? = null, scope: CoroutineScope = appScope, command: suspend () -> Unit): ListenableFuture<*> {
        scope.launch {
            try {
                command()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                done?.set(Unit)
            }
        }
        return done ?: Futures.immediateVoidFuture()
    }

    private fun itemOf(track: SessionTrack, seekable: Boolean): MediaItemData = MediaItemData.Builder(track.id)
        .setMediaMetadata(metadataOf(track, pictureOf))
        .setDurationUs(track.durationMs?.let { it * MS_PER_SECOND } ?: C.TIME_UNSET)
        .setIsSeekable(seekable)
        .build()

    private fun placeholder(uid: String) = MediaItemData.Builder(uid).setIsPlaceholder(true).build()
}
