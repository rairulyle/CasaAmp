package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.StationSong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/* What the like button of now playing stands for: `playing` itself, or the `song` a radio station plays. `track` is null
   while it is not known which track that song is. */
data class PlayingLike(
    val speakerId: String,
    val playing: MediaItem,
    val song: StationSong? = null,
    val track: MediaItem? = null,
) {
    val item: MediaItem? get() = if (song == null) playing else track
}

/* `track` is null for a song that no music service has. */
private data class FoundSong(val song: StationSong, val track: MediaItem?)

/* From 2.11 the server tells which track a station plays. It asks not to search the music services at every change of
   song, so then only the library is asked, and the services once the user likes a song it does not have. */
class PlayingLikes(private val client: MaClient, private val likes: Likes, nowPlaying: Flow<NowPlaying?>, scope: CoroutineScope) {
    private val found = MutableStateFlow<FoundSong?>(null)

    private val named: Flow<PlayingLike?> = combine(nowPlaying, client.state) { now, _ ->
        now?.playingItem?.takeIf { it.canBeLiked }?.let { PlayingLike(now.speakerId, it, now.stationSong.takeIf { client.serverHas(VERSION_2_11) }) }
    }.distinctUntilChanged()

    val current: StateFlow<PlayingLike?> = combine(named, found) { now, found ->
        when {
            now?.song == null || now.song != found?.song -> now
            found.track == null -> now.copy(song = null)
            else -> now.copy(track = found.track)
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            named.collectLatest { now ->
                val song = now?.song?.takeIf { it != found.value?.song } ?: return@collectLatest
                attempt { playingTrack(now.speakerId, libraryOnly = true) }?.let { found.value = FoundSong(song, it) }
            }
        }
    }

    /* `shown` is what the button stood for when it was pressed. */
    suspend fun toggle(shown: PlayingLike): LikeOutcome {
        shown.item?.let { return likes.toggle(it) }
        val track = playingTrack(shown.speakerId, libraryOnly = false)
        shown.song?.let { found.value = FoundSong(it, track) }
        if (track != null) return likes.like(track)
        likes.like(shown.playing)
        return LikeOutcome.LikedStation
    }

    private suspend fun playingTrack(speakerId: String, libraryOnly: Boolean): MediaItem? = client.itemOrNull(
        "players/currently_playing_track",
        buildJsonObject {
            put("player_id", speakerId)
            put("library_only", libraryOnly)
        },
    )
}
