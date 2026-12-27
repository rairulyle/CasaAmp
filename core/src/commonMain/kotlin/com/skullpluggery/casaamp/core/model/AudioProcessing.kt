package com.skullpluggery.casaamp.core.model

import com.skullpluggery.casaamp.core.api.maJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.builtins.nullable

@Serializable
enum class AudioQuality {
    @SerialName("unknown") UNKNOWN,
    @SerialName("low") LOW,
    @SerialName("standard") STANDARD,
    @SerialName("lossless") LOSSLESS,
    @SerialName("hi_res") HI_RES,
}

@Serializable
enum class NormalizationMode {
    @SerialName("disabled") DISABLED,
    @SerialName("dynamic") DYNAMIC,
    @SerialName("measurement_only") MEASUREMENT_ONLY,
    @SerialName("fallback_fixed_gain") FALLBACK_FIXED_GAIN,
    @SerialName("fixed_gain") FIXED_GAIN,
    @SerialName("fallback_dynamic") FALLBACK_DYNAMIC,
    @SerialName("source") SOURCE,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class MeasurementSource {
    @SerialName("unknown") UNKNOWN,
    @SerialName("track") TRACK,
    @SerialName("album") ALBUM,
    @SerialName("live") LIVE,
    @SerialName("fallback") FALLBACK,
}

@Serializable
enum class CrossfadeMode {
    @SerialName("smart_crossfade") SMART_CROSSFADE,
    @SerialName("standard_crossfade") STANDARD_CROSSFADE,
    @SerialName("voice_over") VOICE_OVER,
    @SerialName("disabled") DISABLED,
    @SerialName("source") SOURCE,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class DspState {
    @SerialName("enabled") ENABLED,
    @SerialName("disabled") DISABLED,
    @SerialName("disabled_by_unsupported_group") DISABLED_BY_UNSUPPORTED_GROUP,
    @SerialName("unknown") UNKNOWN,
}

@Serializable
enum class DspFilterType {
    @SerialName("parametric_eq") PARAMETRIC_EQ,
    @SerialName("tone_control") TONE_CONTROL,
    @SerialName("gain") GAIN,
    @SerialName("balance") BALANCE,
    @SerialName("convolution") CONVOLUTION,
    @SerialName("high_low_pass") HIGH_LOW_PASS,
    @SerialName("stereo_width") STEREO_WIDTH,
    @SerialName("crossfeed") CROSSFEED,
    @SerialName("transpose") TRANSPOSE,
    @SerialName("safety_limiter") SAFETY_LIMITER,
    @SerialName("compressor") COMPRESSOR,
    UNKNOWN,
}

@Serializable
data class AudioFidelity(
    val quality: AudioQuality = AudioQuality.UNKNOWN,
    @SerialName("bit_perfect") val bitPerfect: Boolean? = null,
)

@Serializable
data class Normalization(
    val mode: NormalizationMode = NormalizationMode.UNKNOWN,
    @SerialName("measurement_source") val measurementSource: MeasurementSource = MeasurementSource.UNKNOWN,
    @SerialName("target_lufs") val targetLufs: Double? = null,
    @SerialName("measured_lufs") val measuredLufs: Double? = null,
    @SerialName("applied_gain_db") val appliedGainDb: Double? = null,
)

@Serializable
data class QueueProcessing(
    @SerialName("pcm_format") val pcmFormat: AudioFormat? = null,
    val normalization: Normalization? = null,
    @SerialName("playback_speed") val playbackSpeed: Double? = null,
    @SerialName("crossfade_mode") val crossfadeMode: CrossfadeMode = CrossfadeMode.UNKNOWN,
    @SerialName("overlay_active") val overlayActive: Boolean = false,
)

@Serializable
data class DspFilter(val type: DspFilterType = DspFilterType.UNKNOWN, val enabled: Boolean = true)

@Serializable
data class DspDetails(
    val state: DspState = DspState.UNKNOWN,
    @SerialName("input_gain") val inputGain: Double = 0.0,
    @SerialName("output_gain") val outputGain: Double = 0.0,
    val filters: List<DspFilter> = emptyList(),
)

@Serializable
data class OutputDetails(
    @SerialName("player_ids") val playerIds: List<String> = emptyList(),
    val dsp: DspDetails? = null,
    @SerialName("output_format") val outputFormat: AudioFormat? = null,
    val fidelity: AudioFidelity = AudioFidelity(),
    /* The one source channel played (FL, FR), or ALL for both mixed into one; null leaves the channels alone. */
    @SerialName("source_channel") val sourceChannel: String? = null,
)

@Serializable
data class AudioProcessing(
    @SerialName("input_fidelity") val inputFidelity: AudioFidelity = AudioFidelity(),
    @SerialName("queue_processing") val queueProcessing: QueueProcessing? = null,
    val outputs: List<OutputDetails> = emptyList(),
)

/* A chain in a shape this client does not know must not cost the queue item it rides on. */
internal object LenientAudioProcessing : KSerializer<AudioProcessing?> {
    private val strict = AudioProcessing.serializer()
    override val descriptor: SerialDescriptor = strict.descriptor.nullable

    override fun deserialize(decoder: Decoder): AudioProcessing? {
        val element: JsonElement = (decoder as JsonDecoder).decodeJsonElement()
        return runCatching { maJson.decodeFromJsonElement(strict, element) }.getOrNull()
    }

    override fun serialize(encoder: Encoder, value: AudioProcessing?) =
        encoder.encodeSerializableValue(strict.nullable, value)
}
