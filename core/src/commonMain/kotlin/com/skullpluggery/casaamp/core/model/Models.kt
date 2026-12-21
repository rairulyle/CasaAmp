package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.audio.OutputFormat
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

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
    @SerialName("folder") FOLDER,
    @SerialName("unknown") UNKNOWN,
}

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

/* One mapping a newer server shapes differently must not cost the item it belongs to. */
internal object LenientProviderMappings : KSerializer<List<ProviderMapping>> {
    private val strict = ListSerializer(ProviderMapping.serializer())
    override val descriptor: SerialDescriptor = strict.descriptor

    override fun deserialize(decoder: Decoder): List<ProviderMapping> =
        decodeList((decoder as JsonDecoder).decodeJsonElement())

    override fun serialize(encoder: Encoder, value: List<ProviderMapping>) = encoder.encodeSerializableValue(strict, value)
}

/* The server types durations as int but passes on whatever a provider gave it, so 215.4 and 215.0 reach the wire. */
internal object WholeSeconds : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("WholeSeconds", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int =
        (decoder as JsonDecoder).decodeJsonElement().jsonPrimitive.double.roundToInt()

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}

data class StreamQualityInfo(val codec: String, val sampleRate: Int, val bitDepth: Int, val output: OutputFormat? = null)

@Serializable
data class Metadata(
    val images: List<MediaImage> = emptyList(),
    val explicit: Boolean? = null,
    val lyrics: String? = null,
    @SerialName("lrc_lyrics") val lrcLyrics: String? = null,
    val description: String? = null,
)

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
    val artists: List<MediaItem> = emptyList(),
    val album: MediaItem? = null,
    @Serializable(with = WholeSeconds::class) val duration: Int = 0,
    val year: Int? = null,
    @SerialName("album_type") val albumType: String? = null,
    val owner: String = "",
    @SerialName("track_number") val trackNumber: Int = 0,
    @SerialName("disc_number") val discNumber: Int = 0,
    val favorite: Boolean = false,
    val available: Boolean = true,
    @SerialName("is_playable") val isPlayable: Boolean = true,
    @Serializable(with = LenientProviderMappings::class)
    @SerialName("provider_mappings") val providerMappings: List<ProviderMapping> = emptyList(),
) {
    val art: MediaImage?
        get() = image
            ?: metadata?.images?.firstOrNull { it.type == "thumb" }
            ?: metadata?.images?.firstOrNull()
            ?: album?.art

    val artistNames: String get() = artists.joinToString(", ") { it.name }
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
    @Serializable(with = WholeSeconds::class) val duration: Int? = null,
    val image: MediaImage? = null,
    @SerialName("media_item") val mediaItem: MediaItem? = null,
    @SerialName("streamdetails") val streamDetails: StreamDetails? = null,
    val available: Boolean = true,
) {
    val title: String get() = mediaItem?.name?.takeIf { it.isNotEmpty() } ?: name

    val subtitle: String
        get() = mediaItem?.let { item ->
            listOfNotNull(item.artistNames, item.album?.name).filter { it.isNotEmpty() }.joinToString(" · ")
        }.orEmpty()

    val art: MediaImage? get() = image ?: mediaItem?.art
}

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
    @SerialName("next_item") val nextItem: QueueItem? = null,
) {
    fun positionAt(serverNow: Double): Double {
        val sinceUpdate = if (state == PlaybackState.PLAYING) (serverNow - elapsedTimeLastUpdated).coerceAtLeast(0.0) else 0.0
        val position = (elapsedTime + sinceUpdate * playbackSpeed).coerceAtLeast(0.0)
        val duration = currentItem?.duration?.takeIf { it > 0 } ?: return position
        return position.coerceAtMost(duration.toDouble())
    }
}

@Serializable
data class PlayerMedia(
    val uri: String = "",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @Serializable(with = WholeSeconds::class) val duration: Int? = null,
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
    @SerialName("group_members") val groupMembers: List<String> = emptyList(),
    @SerialName("can_group_with") val canGroupWith: List<String> = emptyList(),
    @SerialName("synced_to") val syncedTo: String? = null,
    @SerialName("active_group") val activeGroup: String? = null,
    @SerialName("active_source") val activeSource: String? = null,
    @SerialName("current_media") val currentMedia: PlayerMedia? = null,
    @SerialName("supported_features") val supportedFeatures: List<String> = emptyList(),
    @SerialName("hide_in_ui") val hideInUi: Boolean = false,
    val private: Boolean = false,
    val icon: String = "speaker",
)
