package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.serverImageUrl
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.StreamDetails

/* Only what the UI reads, so StateFlow equality filters out events that change nothing shown. */
data class NowPlaying(
    val speakerId: String,
    val speakerName: String,
    val speakerAvailable: Boolean,
    val queueId: String?,
    val shuffle: Boolean,
    val repeat: RepeatMode,
    val queueItemCount: Int,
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
    val trackRef: Pair<String, String>?,
) {
    fun artUrl(size: ArtSize): String? = artworkUrl(baseUrl, image, size) ?: serverImageUrl(baseUrl, imageUrl)
}

/** The stream of the current queue item and the ids its output is listed under: the speaker and its group leader. */
data class PlayingStream(val details: StreamDetails, val speakerIds: Set<String>)

/* A speaker and what it plays: its group leader's queue, while that queue is the leader's source.
   Transport commands go to the queue only while it also has a current item. */
internal class PlaybackSource(val player: Player, val leader: Player, queue: PlayerQueue?) {
    val activeQueue: PlayerQueue? =
        queue?.takeIf { leader.activeSource == null || leader.activeSource == it.queueId }
    val transportQueue: PlayerQueue? = activeQueue?.takeIf { it.currentItem != null }
    val duration: Int? = transportQueue?.currentItem?.duration ?: leader.currentMedia?.duration
}

internal fun sourceOf(player: Player, all: List<Player>, queues: Map<String, PlayerQueue>): PlaybackSource {
    val leader = leaderOf(player, all)
    return PlaybackSource(player, leader, leader.activeSource?.let(queues::get) ?: queues[leader.playerId])
}

private fun subtitleOf(media: PlayerMedia?) =
    listOfNotNull(media?.artist, media?.album).filter { it.isNotEmpty() }.joinToString(" · ")

internal fun nowPlayingOf(source: PlaybackSource, baseUrl: String): NowPlaying {
    val player = source.player
    val queue = source.activeQueue
    val item = source.transportQueue?.currentItem
    val media = source.leader.currentMedia
    val state = source.transportQueue?.state ?: source.leader.playbackState
    return NowPlaying(
        speakerId = player.playerId,
        speakerName = player.name,
        speakerAvailable = player.available,
        queueId = queue?.queueId,
        shuffle = queue?.shuffleEnabled ?: false,
        repeat = queue?.repeatMode ?: RepeatMode.UNKNOWN,
        queueItemCount = queue?.itemCount ?: 0,
        title = item?.title ?: media?.title.orEmpty(),
        subtitle = item?.subtitle ?: subtitleOf(media),
        baseUrl = baseUrl,
        image = item?.art,
        imageUrl = media?.imageUrl,
        duration = source.duration,
        isPlaying = player.available && state == PlaybackState.PLAYING,
        canSeek = item != null && (source.duration ?: 0) > 0,
        hasQueue = item != null,
        audioFormat = item?.streamDetails?.audioFormat,
        trackRef = item?.mediaItem?.takeIf { it.mediaType == MediaType.TRACK }?.let { it.itemId to it.provider },
    )
}

internal fun playingStreamOf(source: PlaybackSource): PlayingStream? =
    source.transportQueue?.currentItem?.streamDetails?.let {
        PlayingStream(it, setOf(source.player.playerId, source.leader.playerId))
    }
