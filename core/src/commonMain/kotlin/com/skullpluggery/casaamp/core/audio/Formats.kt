package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality

private const val UNKNOWN_CODEC = "?"
internal const val CD_DEPTH = 16
internal const val CD_MAX_RATE = 48_000
private const val STANDARD_MIN_KBPS = 256
private const val BITS_PER_SECOND_FROM = 10_000

private val pcmCodecs = setOf(
    "pcm", "s16le", "s24le", "s32le", "f32le", "f64le", "s16be", "s24be", "s32be", "pcm_bluray", "pcm_dvd",
)
private val floatCodecs = setOf("f32le", "f64le")
private val dsdCodecs = setOf("dsf", "dsd_lsbf", "dsd_msbf", "dsd_lsbf_planar", "dsd_msbf_planar")

/*
 * Music Assistant's ContentType.is_lossless (music_assistant_models/enums.py), except that it also counts
 * the G.711 telephone codecs alaw and mulaw as PCM; those are lossy and are not counted here.
 */
private val losslessCodecs = pcmCodecs + dsdCodecs + setOf(
    "flac", "aiff", "wav", "alac", "wavpack", "tak", "ape", "wmalossless", "truehd", "ralf",
)

/*
 * The members of Music Assistant's ContentType that its rating counts as lossy (with a bit rate), plus G.711.
 * Lossless-capable containers it cannot see into without a probe (mpeg, nut) and those it lists as neither
 * (dtshd, dtsx) are unknown here rather than lossy.
 */
private val lossyCodecs = setOf(
    "ogg", "m4a", "mp4", "mp4a", "m4b", "mp3", "wma", "wmav2", "wmapro", "mpc", "aac", "opus", "vorbis", "ac3", "eac3",
    "dts", "cook", "mp2", "mp1", "dra", "atrac3", "adpcm_ima_qt", "adpcm_ms", "adpcm_swf", "amr_nb", "amr_wb", "speex",
    "alaw", "mulaw", "g722", "g726",
)

internal enum class CodecFamily { LOSSLESS, LOSSY, UNKNOWN }

/* The server rates by the probed codec when it has one, else by the container (get_audio_quality). */
internal val AudioFormat.codec: String
    get() = codecType.lowercase().takeUnless { it.isBlank() || it == UNKNOWN_CODEC } ?: contentType.lowercase()

internal val AudioFormat.family: CodecFamily
    get() = when (codec) {
        in losslessCodecs -> CodecFamily.LOSSLESS
        in lossyCodecs -> CodecFamily.LOSSY
        else -> CodecFamily.UNKNOWN
    }

/* Some providers give bits per second: read as Music Assistant's get_bit_rate does (helpers/audio.py). */
internal val AudioFormat.kbps: Int get() = if (bitRate >= BITS_PER_SECOND_FROM) bitRate / 1000 else bitRate

internal val AudioFormat.isPcm: Boolean get() = codec in pcmCodecs

internal val AudioFormat.isHiRes: Boolean get() = bitDepth > CD_DEPTH || sampleRate > CD_MAX_RATE

internal val AudioFormat.isFloat: Boolean get() = codec in floatCodecs

/* DSD is one bit at a very high rate; the depth the server lists for it is the size of its bytes. */
internal val AudioFormat.sampleDepth: Int? get() = bitDepth.takeUnless { codec in dsdCodecs }

/* A float or wider container holds the source's samples untouched, so it carries no more depth than the source. */
internal fun carriedDepth(source: AudioFormat?, delivered: AudioFormat): Int? {
    if (delivered.family != CodecFamily.LOSSLESS) return null
    val sourceDepth = source?.takeIf { it.family == CodecFamily.LOSSLESS }?.sampleDepth
    if (delivered.isFloat) return sourceDepth
    return listOfNotNull(delivered.sampleDepth, sourceDepth).minOrNull()
}

/* Music Assistant's get_audio_quality (controllers/streams/audio_processing.py). */
internal fun ratingOf(format: AudioFormat): AudioQuality = when (format.family) {
    CodecFamily.UNKNOWN -> AudioQuality.UNKNOWN
    CodecFamily.LOSSLESS -> if (format.isHiRes) AudioQuality.HI_RES else AudioQuality.LOSSLESS
    CodecFamily.LOSSY -> when {
        format.kbps <= 0 -> AudioQuality.UNKNOWN
        format.kbps >= STANDARD_MIN_KBPS -> AudioQuality.STANDARD
        else -> AudioQuality.LOW
    }
}

enum class QualityTier { HI_RES, LOSSLESS }

fun tierOf(quality: AudioQuality): QualityTier? = when (quality) {
    AudioQuality.HI_RES -> QualityTier.HI_RES
    AudioQuality.LOSSLESS -> QualityTier.LOSSLESS
    else -> null
}

data class FormatParts(
    val codec: String,
    val lossless: Boolean,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val bitRate: Int? = null,
    val isFloat: Boolean = false,
)

internal fun partsOf(format: AudioFormat): FormatParts? {
    val lossless = when (format.family) {
        CodecFamily.UNKNOWN -> return null
        CodecFamily.LOSSLESS -> true
        CodecFamily.LOSSY -> false
    }
    return FormatParts(
        codec = when (format.codec) {
            in pcmCodecs -> "PCM"
            in dsdCodecs -> "DSD"
            else -> format.codec.uppercase()
        },
        lossless = lossless,
        bitDepth = format.sampleDepth?.takeIf { lossless && it > 0 },
        sampleRate = format.sampleRate.takeIf { it > 0 },
        bitRate = format.kbps.takeIf { !lossless && it > 0 },
        isFloat = format.isFloat,
    )
}
