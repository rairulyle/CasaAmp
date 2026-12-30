package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.Placeholder
import com.skullpluggery.casaamp.core.image.artworkUrl
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.image.serverImageUrl
import com.skullpluggery.casaamp.core.library.albumPage
import com.skullpluggery.casaamp.core.library.artistPage
import com.skullpluggery.casaamp.core.library.ownPage
import com.skullpluggery.casaamp.core.library.podcastPage
import com.skullpluggery.casaamp.core.model.Chapter
import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerMedia
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.Progress
import com.skullpluggery.casaamp.core.model.RepeatMode
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.model.isSpoken
import com.skullpluggery.casaamp.core.queues.isStarting

private const val SKIP_SECONDS = 10
private const val SPOKEN_SKIP_SECONDS = 30

/* The song a radio station says it plays. */
data class StationSong(val artist: String, val title: String)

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
    val artist: String,
    val album: String,
    val baseUrl: String,
    val image: MediaImage?,
    val imageUrl: String?,
    val duration: Int?,
    val isPlaying: Boolean,
    val canSeek: Boolean,
    val hasQueue: Boolean,
    val trackRef: Pair<String, String>?,
    val artistPage: MediaItem?,
    val albumPage: MediaItem?,
    /* An endless mix orders itself: the server refuses to change its shuffle and repeat. */
    val ordersItself: Boolean = false,
    val playingItem: MediaItem? = null,
    val playingFrom: PlayingFrom? = null,
    val stationSong: StationSong? = null,
    /* Of an audiobook or a podcast episode: the one it is in now. */
    val chapter: Chapter? = null,
    /* Nothing is heard yet: the server may already say that it plays. */
    val isStarting: Boolean = false,
    /* That has lasted long enough for words, icons and buttons to say so. */
    val showsStarting: Boolean = false,
    val isExplicit: Boolean = false,
    val speed: Double = NORMAL_SPEED,
    val stops: StopReach? = null,
) {
    /* For what moves with the music. */
    val isHeard: Boolean get() = isPlaying && !isStarting

    /* For what tells in words or signs that music plays. */
    val showsPlaying: Boolean get() = isPlaying && !showsStarting

    val hasTrack: Boolean get() = title.isNotBlank()
    val isRadio: Boolean get() = playingItem?.mediaType == MediaType.RADIO

    /* An audiobook or a podcast episode. */
    val isSpoken: Boolean get() = playingItem?.mediaType?.isSpoken == true


    /* A live station never ends and has no order: skipping needs something else in the queue. */
    val canSkip: Boolean get() = hasQueue && !(isRadio && queueItemCount <= 1)
    val seekable: Boolean get() = canSeek && (duration ?: 0) > 0
    val canReorder: Boolean get() = hasQueue && !ordersItself && !isRadio && !isSpoken
    val canHaveLyrics: Boolean get() = !isRadio && !isSpoken

    /* An audiobook or a podcast episode moves by `skipSeconds` as well. */
    val skipsSeconds: Boolean get() = isSpoken && canSeek

    /* The server refuses another speed for music, and for what it does not know the length of. */
    val hasSpeed: Boolean get() = isSpoken && canSeek

    /* Where the chapter's name leads: the page that lists it with the others. */
    val chapterPage: MediaItem? get() = playingItem?.takeIf { it.mediaType == MediaType.AUDIOBOOK }?.ownPage

    val sourceBeyondTrack: PlayingFrom? get() = playingFrom?.takeUnless { it.namedByTrack }

    val subtitle: String get() = detailsLine(chapter?.name, artist, album)

    /* Where the whole of that does not fit: without the album, unless that is all there is. */
    val shortSubtitle: String get() = detailsLine(chapter?.name, artist).ifEmpty { album }

    fun artUrl(size: ArtSize): String? = artworkUrl(baseUrl, image, size) ?: serverImageUrl(baseUrl, imageUrl)
    val placeholder: Placeholder get() = playingItem.placeholder
}

/* How far a skip forward or back goes. */
val NowPlaying?.skipSeconds: Int get() = if (this?.isSpoken == true) SPOKEN_SKIP_SECONDS else SKIP_SECONDS

/* How much of the whole item is behind `position`, from 0 to 1. Null where it has no end, or its position is not known: a
   speaker that plays from elsewhere tells of none. */
fun NowPlaying.playedPart(position: Double): Double? =
    duration?.takeIf { hasQueue && it > 0 }?.let { (position / it).coerceIn(0.0, 1.0) }

/* What plays, how it is streamed and where it is, all of the same track. No `stream` while the new track's is not known yet. */
data class PlayingNow(val track: NowPlaying, val stream: PlayingStream?, val progress: Progress? = null)

data class PlayingStream(val details: StreamDetails, val speakerId: String, val leaderId: String, val queueId: String, val item: MediaItem? = null)

/* A speaker and what it plays: its group leader's queue, while that queue is the leader's source.
   Transport commands go to the queue only while it also has a current item. */
internal class PlaybackSource(val player: Player, val leader: Player, queue: PlayerQueue?) {
    val playsAlong: Boolean = leader.playerId != player.playerId
    val activeQueue: PlayerQueue? =
        queue?.takeIf { leader.activeSource == null || leader.activeSource == it.queueId }
    val transportQueue: PlayerQueue? = activeQueue?.takeIf { it.currentItem != null }

    /* A player tells of the next track after its queue does, and would lend it the last one's artwork until then. */
    val media: PlayerMedia? = leader.currentMedia?.takeUnless { media ->
        val itemId = transportQueue?.currentItem?.queueItemId
        itemId != null && media.queueItemId != null && media.queueItemId != itemId
    }

    /* A station has none: what its media tells is that of the song it plays now, while the position is of the whole stream. */
    val duration: Int? = transportQueue?.currentItem.let { item ->
        if (item?.mediaItem?.mediaType == MediaType.RADIO) null else item?.duration ?: media?.duration
    }
    val title: String = transportQueue?.currentItem?.title ?: media?.title.orEmpty()
    val state: PlaybackState = transportQueue?.state ?: leader.playbackState
    val isPlaying: Boolean = player.available && state == PlaybackState.PLAYING
    val isStarting: Boolean = player.available && activeQueue?.isStarting == true
    val showsStarting: Boolean = isStarting && activeQueue?.showsStarting == true

    /* A second press while music is on its way would start it over once it plays. Until the wait shows, the button of a
       speaker that plays still offers a pause, and gives it. */
    val ignoresPlayPause: Boolean = isStarting && (showsStarting || !isPlaying)
    val isSpoken: Boolean = transportQueue?.currentItem?.mediaItem?.mediaType?.isSpoken == true
    val chapters: List<Chapter> = transportQueue?.currentItem?.mediaItem?.takeIf { isSpoken }?.chapters.orEmpty()
}

internal fun sourceOf(player: Player, all: List<Player>, queues: Map<String, PlayerQueue>): PlaybackSource {
    val leader = groupLeaderOf(player, all)
    return PlaybackSource(player, leader, leader.activeSource?.let(queues::get) ?: queues[leader.playerId])
}

internal fun nowPlayingOf(source: PlaybackSource, baseUrl: String, position: Double = 0.0): NowPlaying {
    val player = source.player
    val queue = source.activeQueue
    val item = source.transportQueue?.currentItem
    val media = source.media
    return NowPlaying(
        speakerId = player.playerId,
        speakerName = player.name,
        speakerAvailable = player.available,
        queueId = queue?.queueId,
        shuffle = queue?.shuffleEnabled ?: false,
        repeat = queue?.repeatMode ?: RepeatMode.UNKNOWN,
        queueItemCount = queue?.itemCount ?: 0,
        title = source.title,
        artist = (if (item != null) item.mediaItem?.byline else media?.artist).orEmpty(),
        album = (if (item != null) item.mediaItem?.album?.name else media?.album).orEmpty(),
        baseUrl = baseUrl,
        image = item?.art,
        imageUrl = media?.imageUrl,
        duration = source.duration,
        isPlaying = source.isPlaying,
        canSeek = item != null && (source.duration ?: 0) > 0,
        hasQueue = item != null,
        trackRef = item?.mediaItem?.takeIf { it.mediaType == MediaType.TRACK }?.let { it.itemId to it.provider },
        artistPage = item?.mediaItem?.let { it.artistPage ?: it.podcastPage },
        albumPage = item?.mediaItem?.albumPage,
        ordersItself = queue?.isDynamic ?: false,
        playingItem = item?.mediaItem?.identity,
        playingFrom = source.transportQueue?.let(::playingFromOf),
        stationSong = media?.takeIf { item?.mediaItem?.mediaType == MediaType.RADIO }?.let(::stationSongOf),
        chapter = source.chapters.at(position),
        isStarting = source.isStarting,
        showsStarting = source.showsStarting,
        isExplicit = item?.mediaItem?.isExplicit == true,
        speed = source.transportQueue?.takeIf { source.isSpoken }?.playbackSpeed ?: NORMAL_SPEED,
        stops = source.stops,
    )
}

/* Talk, advertisements and a station that names no songs come without an artist. */
private fun stationSongOf(media: PlayerMedia): StationSong? =
    if (media.artist.isNullOrBlank() || media.title.isNullOrBlank()) null else StationSong(media.artist, media.title)

/* Only what tells whether an item listed somewhere is this one, and whether it is liked. From 2.11 the server keeps a queue's
   items with what the user who queued them thought of them, so a dislike there may be someone else's: only the answer for
   the user of this app tells of one. */
internal val MediaItem.identity: MediaItem
    get() = MediaItem(itemId = itemId, provider = provider, name = name, uri = uri, mediaType = mediaType, providerMappings = providerMappings, favorite = favorite.takeIf { it == true })

internal fun playingStreamOf(source: PlaybackSource): PlayingStream? =
    source.transportQueue?.let { queue ->
        val item = queue.currentItem
        item?.streamDetails?.let { PlayingStream(it, source.player.playerId, source.leader.playerId, queue.queueId, item.mediaItem?.identity) }
    }
