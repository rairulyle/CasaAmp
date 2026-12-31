@file:UseSerializers(WholeNumber::class)

package com.skullpluggery.casaamp.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.UseSerializers

@Serializable
enum class PlaybackState {
    @SerialName("idle") IDLE,
    @SerialName("paused") PAUSED,
    @SerialName("playing") PLAYING,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class RepeatMode {
    @SerialName("off") OFF,
    @SerialName("one") ONE,
    @SerialName("all") ALL,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class MediaType {
    @SerialName("artist") ARTIST,
    @SerialName("album") ALBUM,
    @SerialName("track") TRACK,
    @SerialName("playlist") PLAYLIST,
    @SerialName("radio") RADIO,
    @SerialName("genre") GENRE,
    @SerialName("audiobook") AUDIOBOOK,
    @SerialName("podcast") PODCAST,
    @SerialName("podcast_episode") PODCAST_EPISODE,
    @SerialName("folder") FOLDER,
    @SerialName("unknown") UNKNOWN,
}

/* Listened to from where it was left, and skipped through by more than music. */
val MediaType.isSpoken: Boolean get() = this == MediaType.AUDIOBOOK || this == MediaType.PODCAST || this == MediaType.PODCAST_EPISODE

enum class PlayOption(val wire: String) { PLAY("play"), REPLACE("replace"), NEXT("next"), ADD("add") }

@Serializable
data class MediaImage(
    val type: String = "",
    val path: String = "",
    val provider: String = "",
    @SerialName("remotely_accessible") val remotelyAccessible: Boolean = false,
    @SerialName("proxy_id") val proxyId: String? = null,
)

@Serializable
data class AudioFormat(
    @SerialName("content_type") val contentType: String = "?",
    @SerialName("sample_rate") val sampleRate: Int = 44100,
    @SerialName("bit_depth") val bitDepth: Int = 16,
    val channels: Int = 2,
    @SerialName("codec_type") val codecType: String = "?",
    @SerialName("bit_rate") val bitRate: Int = 0,
)

@Serializable
data class ProviderMapping(
    @SerialName("item_id") val itemId: String = "",
    @SerialName("provider_domain") val providerDomain: String = "",
    @SerialName("provider_instance") val providerInstance: String = "",
    val available: Boolean = true,
    @SerialName("in_library") val inLibrary: Boolean? = null,
    @SerialName("audio_format") val audioFormat: AudioFormat? = null,
)

data class StreamQualityInfo(val codec: String, val sampleRate: Int, val bitDepth: Int)

/* `position` is its number, by which the server starts a book at it; `start` is in seconds. */
@Serializable
data class Chapter(val position: Int = 0, val name: String = "", val start: Double = 0.0)

/* Of a person or a group, as "1951-04-23", "1951-04" or "1951". */
@Serializable
data class LifeSpan(val begin: String? = null, val end: String? = null, val ended: Boolean = false)

@Serializable
data class Metadata(
    @Serializable(with = LenientList::class) val images: List<MediaImage> = emptyList(),
    val explicit: Boolean? = null,
    val lyrics: String? = null,
    @SerialName("lrc_lyrics") val lrcLyrics: String? = null,
    val description: String? = null,
    @Serializable(with = LenientList::class) val chapters: List<Chapter> = emptyList(),
    /* The higher, the more popular, on a scale of the music service's own. */
    val popularity: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("life_span") val lifeSpan: LifeSpan? = null,
    @SerialName("artist_entity_type") val artistEntityType: String? = null,
)

/* Who may change a playlist of Music Assistant's own, from 2.11. */
@Serializable
data class PlaylistAccess(val owner: String? = null, val collaborative: Boolean = false)

/* One class for full items, summary items and item mappings: they differ only in which keys are present. */
@Serializable
data class MediaItem(
    @SerialName("item_id") val itemId: String,
    val provider: String = "",
    val name: String = "",
    @SerialName("sort_name") val sortName: String? = null,
    val version: String = "",
    val uri: String = "",
    @SerialName("media_type") val mediaType: MediaType = MediaType.UNKNOWN,
    val image: MediaImage? = null,
    val metadata: Metadata? = null,
    @Serializable(with = CreditedArtists::class) val artists: List<MediaItem> = emptyList(),
    val album: MediaItem? = null,
    val duration: Int = 0,
    val year: Int? = null,
    @SerialName("album_type") val albumType: String? = null,
    val owner: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    /* False is a dislike from 2.11, and only "not liked" before. */
    val favorite: Boolean? = null,
    val available: Boolean = true,
    @SerialName("is_playable") val isPlayable: Boolean = true,
    @SerialName("is_editable") val isEditable: Boolean = false,
    val access: PlaylistAccess? = null,
    @Serializable(with = LenientList::class)
    @SerialName("provider_mappings") val providerMappings: List<ProviderMapping> = emptyList(),
    @Serializable(with = CreditedNames::class) val authors: List<String> = emptyList(),
    @Serializable(with = CreditedNames::class) val narrators: List<String> = emptyList(),
    val publisher: String? = null,
    /* 0 also where the server has not counted them. */
    @SerialName("total_episodes") val totalEpisodes: Int? = null,
    val podcast: MediaItem? = null,
    /* Of an episode: the higher, the newer. */
    val position: Int? = null,
    @SerialName("fully_played") val fullyPlayed: Boolean? = null,
    @SerialName("resume_position_ms") val resumePositionMs: Int? = null,
    /* Of a folder: what it is browsed by, `<provider instance>://<folder>/<folder>`. */
    val path: String? = null,
) {
    val art: MediaImage?
        get() = image
            ?: metadata?.images?.firstOrNull { it.type == "thumb" }
            ?: metadata?.images?.firstOrNull()
            ?: album?.art
            ?: podcast?.art

    val artistNames: String get() = artists.map { it.name }.filter { it.isNotEmpty() }.joinToString(", ")

    /* Whom or what it is by. */
    val byline: String
        get() = when (mediaType) {
            MediaType.AUDIOBOOK -> authors.joinToString(", ")
            MediaType.PODCAST -> publisher.orEmpty()
            MediaType.PODCAST_EPISODE -> podcast?.name.orEmpty()
            else -> artistNames
        }

    val isExplicit: Boolean get() = metadata?.explicit == true

    val chapters: List<Chapter> get() = metadata?.chapters.orEmpty().sortedBy { it.start }
}

@Serializable
data class StreamDetails(
    val provider: String = "",
    @SerialName("audio_format") val audioFormat: AudioFormat? = null,
    @Serializable(with = LenientAudioProcessing::class)
    @SerialName("audio_processing") val audioProcessing: AudioProcessing? = null,
)

@Serializable
data class QueueItem(
    @SerialName("queue_item_id") val queueItemId: String,
    @SerialName("queue_id") val queueId: String,
    val name: String = "",
    val duration: Int? = null,
    val image: MediaImage? = null,
    @SerialName("media_item") val mediaItem: MediaItem? = null,
    @SerialName("streamdetails") val streamDetails: StreamDetails? = null,
    val available: Boolean = true,
    @SerialName("added_by_autoplay") val addedByAutoplay: Boolean = false,
    val origin: QueueItemOrigin? = null,
    @SerialName("extra_attributes") val extras: QueueItemExtras = QueueItemExtras(),
) {
    val title: String get() = mediaItem?.name?.takeIf { it.isNotEmpty() } ?: name

    val subtitle: String
        get() = detailsLine(mediaItem?.byline, mediaItem?.album?.name)

    val art: MediaImage? get() = image ?: mediaItem?.art
}

/* The album, playlist or other item it was queued from; servers before 2.11 do not tell. */
@Serializable
data class QueueItemOrigin(val container: MediaItem? = null)

@Serializable
data class QueueItemExtras(
    @SerialName("party_guest") val partyGuest: Boolean = false,
    @SerialName("party_boosted") val partyBoosted: Boolean = false,
)

@Serializable
data class QueueExtras(
    /* Only while the server works on starting something: a press on next has it false until the start a second later. */
    @SerialName("play_action_in_progress") val starting: Boolean = false,
)

@Serializable
data class PlayerQueue(
    @SerialName("queue_id") val queueId: String,
    val active: Boolean = false,
    @SerialName("display_name") val displayName: String = "",
    val available: Boolean = true,
    @SerialName("items") val itemCount: Int = 0,
    @SerialName("shuffle_enabled") val shuffleEnabled: Boolean = false,
    @SerialName("repeat_mode") val repeatMode: RepeatMode = RepeatMode.UNKNOWN,
    @SerialName("current_index") val currentIndex: Int? = null,
    @SerialName("elapsed_time") val elapsedTime: Double = 0.0,
    @SerialName("elapsed_time_last_updated") val elapsedTimeLastUpdated: Double = 0.0,
    @SerialName("playback_speed") val playbackSpeed: Double = 1.0,
    val state: PlaybackState = PlaybackState.UNKNOWN,
    @SerialName("current_item") val currentItem: QueueItem? = null,
    @SerialName("is_dynamic") val isDynamic: Boolean = false,
    @SerialName("autoplay_enabled") val autoplayEnabled: Boolean? = null,
    @SerialName("crossfade_enabled") val crossfadeEnabled: Boolean? = null,
    @Serializable(with = LenientList::class) val sources: List<MediaItem> = emptyList(),
    @SerialName("extra_attributes") val extras: QueueExtras = QueueExtras(),
    /* Not from the server: see `heldUntilStarted`. */
    @Transient val startsBy: Double? = null,
    @Transient val gaveUpWaiting: Boolean = false,
    /* It was said to play for long without a position, and has told none since. */
    @Transient val tellsNoPosition: Boolean = false,
    /* How many commands that start the music were sent from here and not answered yet. */
    @Transient val asked: Int = 0,
    /* Those of them that came of a press on Play, not of a skip or a seek. */
    @Transient val askedToPlay: Int = 0,
    /* Until when the start is awaited that the server agreed to: see `answered`. */
    @Transient val agreedUntil: Double? = null,
    /* When a start that was asked for here was agreed to, until a stop or a pause from here. */
    @Transient val startedAt: Double? = null,
    /* From when on it is said that nothing is heard yet of music that is on its way, and whether that is so now. */
    @Transient val showsStartingAt: Double? = null,
    @Transient val showsStarting: Boolean = false,
) {
    val progress: Progress
        get() = Progress(
            elapsed = elapsedTime,
            stamp = elapsedTimeLastUpdated,
            speed = playbackSpeed.takeIf { state == PlaybackState.PLAYING } ?: 0.0,
            duration = currentItem?.duration?.takeIf { it > 0 },
            startsBy = startsBy,
        )

    fun positionAt(serverNow: Double): Double = progress.at(serverNow)
}

/* Where a track was at `stamp` on the server's clock, and how fast it goes on from there. One that was named but not heard to
   have started waits there until `startsBy`. */
data class Progress(val elapsed: Double, val stamp: Double, val speed: Double, val duration: Int?, val startsBy: Double? = null) {
    fun at(serverNow: Double): Double {
        val position = (elapsed + (serverNow - (startsBy ?: stamp)).coerceAtLeast(0.0) * speed).coerceAtLeast(0.0)
        return if (duration == null) position else position.coerceAtMost(duration.toDouble())
    }
}

@Serializable
data class PlayerMedia(
    val uri: String = "",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    val duration: Int? = null,
    @SerialName("queue_item_id") val queueItemId: String? = null,
)

@Serializable
data class Player(
    @SerialName("player_id") val playerId: String,
    val provider: String = "",
    val type: String = "",
    val name: String = "",
    val available: Boolean = true,
    val enabled: Boolean = true,
    @SerialName("playback_state") val playbackState: PlaybackState = PlaybackState.UNKNOWN,
    @SerialName("volume_level") val volumeLevel: Int? = null,
    @SerialName("volume_muted") val volumeMuted: Boolean? = null,
    val powered: Boolean? = null,
    @SerialName("volume_control") val volumeControl: String? = null,
    @SerialName("mute_control") val muteControl: String? = null,
    @SerialName("group_members") val groupMembers: List<String> = emptyList(),
    @SerialName("static_group_members") val staticGroupMembers: List<String> = emptyList(),
    @SerialName("can_group_with") val canGroupWith: List<String> = emptyList(),
    @SerialName("synced_to") val syncedTo: String? = null,
    @SerialName("active_group") val activeGroup: String? = null,
    @SerialName("active_source") val activeSource: String? = null,
    @SerialName("current_media") val currentMedia: PlayerMedia? = null,
    @SerialName("supported_features") val supportedFeatures: List<String> = emptyList(),
    @SerialName("hide_in_ui") val hideInUi: Boolean = false,
    val private: Boolean = false,
    val icon: String = "speaker",
    @SerialName("sleep_timer_expires_at") val sleepTimerExpiresAt: Double? = null,
    @SerialName("sleep_timer_mode") val sleepTimerMode: String? = null,
    @SerialName("output_protocols") val outputProtocols: List<OutputProtocol> = emptyList(),
    @SerialName("active_output_protocol") val activeOutputProtocol: String? = null,
) {
    /* The server names one only while the player plays; a player that a native group carries along has none. */
    val reachedVia: String? get() = activeProtocol?.name?.takeIf { it.isNotBlank() }

    internal val activeProtocol: OutputProtocol?
        get() = outputProtocols.firstOrNull { it.id == activeOutputProtocol || (it.isNative && activeOutputProtocol == NATIVE_PROTOCOL) }
}

private const val NATIVE_PROTOCOL = "native"

@Serializable
data class OutputProtocol(
    @SerialName("output_protocol_id") val id: String = "",
    val name: String = "",
    @SerialName("is_native") val isNative: Boolean = false,
    @SerialName("protocol_domain") val domain: String = "",
)
