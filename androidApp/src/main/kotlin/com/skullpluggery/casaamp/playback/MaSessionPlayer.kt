package com.skullpluggery.casaamp.playback

import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.ui.tv.nowplaying.SKIP_SECONDS
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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

fun sessionPlayerStateOf(nowPlaying: NowPlaying?): SessionPlayerState {
    if (nowPlaying == null || !nowPlaying.speakerAvailable || (nowPlaying.title.isBlank() && !nowPlaying.hasQueue)) return idle
    val track = SessionTrack(
        id = "${nowPlaying.title}\n${nowPlaying.subtitle}",
        title = nowPlaying.title,
        artist = nowPlaying.subtitle,
        artworkUrl = nowPlaying.artUrl(ArtSize.S512),
        durationMs = nowPlaying.duration?.takeIf { it > 0 }?.let { it * MS_PER_SECOND },
    )
    val commands = transportCommands +
        (if (nowPlaying.hasQueue) queueCommands else emptySet()) +
        (if (nowPlaying.canSeek) seekCommands else emptySet())
    return SessionPlayerState(Player.STATE_READY, nowPlaying.isPlaying, track, commands)
}

private const val PREVIOUS_UID = "previous"
private const val NEXT_UID = "next"

/* Mirrors this TV's own player in Music Assistant and sends its commands there. The queue lives on the
   server, so next and previous need neighbours to step to: placeholders stand on either side of the
   current track, and the step itself goes to the server. Controllers outside the app get no timeline
   command, so they never see the placeholders. */
@OptIn(UnstableApi::class)
class MaSessionPlayer(
    private val speaker: SelectedSpeaker,
    private val appScope: CoroutineScope,
    mainScope: CoroutineScope,
) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val watcher: Job = mainScope.launch { speaker.ownNowPlaying.collect { invalidateState() } }

    override fun getState(): State {
        val session = sessionPlayerStateOf(speaker.ownNowPlaying.value)
        val track = session.track
        val builder = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAll(*session.commands.toIntArray()).build())
            .setPlayWhenReady(session.playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
            .setPlaybackState(session.playbackState)
            .setSeekForwardIncrementMs(SKIP_SECONDS * MS_PER_SECOND)
            .setSeekBackIncrementMs(SKIP_SECONDS * MS_PER_SECOND)
        if (track == null) return builder.build()
        val current = itemOf(track, seekable = Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM in session.commands)
        val steps = Player.COMMAND_SEEK_TO_NEXT in session.commands
        return builder
            .setPlaylist(if (steps) listOf(placeholder(PREVIOUS_UID), current, placeholder(NEXT_UID)) else listOf(current))
            .setCurrentMediaItemIndex(if (steps) 1 else 0)
            .setContentPositionMs { (speaker.ownPosition() * MS_PER_SECOND).toLong() }
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> =
        send { if (playWhenReady) speaker.resumeOwn() else speaker.pauseOwn() }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = when (seekCommand) {
        Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> send { speaker.nextOwn() }
        Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> send { speaker.previousOwn() }
        Player.COMMAND_SEEK_FORWARD -> send { speaker.skipOwn(SKIP_SECONDS) }
        Player.COMMAND_SEEK_BACK -> send { speaker.skipOwn(-SKIP_SECONDS) }
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> send { speaker.seekOwn((positionMs / MS_PER_SECOND).toInt()) }
        else -> Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        watcher.cancel()
        return Futures.immediateVoidFuture()
    }

    private fun send(command: suspend () -> Unit): ListenableFuture<*> {
        appScope.launch {
            try {
                command()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return Futures.immediateVoidFuture()
    }

    private fun itemOf(track: SessionTrack, seekable: Boolean): MediaItemData {
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setArtworkUri(track.artworkUrl?.let(Uri::parse))
            .build()
        return MediaItemData.Builder(track.id)
            .setMediaMetadata(metadata)
            .setDurationUs(track.durationMs?.let { it * MS_PER_SECOND } ?: C.TIME_UNSET)
            .setIsSeekable(seekable)
            .build()
    }

    private fun placeholder(uid: String) = MediaItemData.Builder(uid).setIsPlaceholder(true).build()
}
