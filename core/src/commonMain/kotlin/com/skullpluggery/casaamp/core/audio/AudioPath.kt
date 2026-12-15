package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames

private const val FULL_SCORE = 100
private const val FULL_VOLUME = 100
private const val NORMAL_SPEED = 1.0

/** This device, when it is the speaker: what it decodes, the level of its in-app volume, and its detected output. */
data class LocalStage(val decoded: StreamQualityInfo?, val output: OutputFormat?, val volumeLevel: Int, val muted: Boolean)

enum class DeductionReason(val points: Int) {
    LOSSY_SOURCE_LOW(50),
    LOSSY_SOURCE(35),
    LOSSY_DELIVERY(35),
    RESAMPLED(15),
    REDUCED_DEPTH(10),
    DSP(10),
    PLAYBACK_SPEED(10),
    NORMALISATION(5),
    CROSSFADE(3),
    IN_APP_VOLUME(5),
    OUTPUT_RESAMPLED(15),
    OUTPUT_REDUCED_DEPTH(10),
}

data class Deduction(val reason: DeductionReason) {
    val points: Int get() = reason.points
}

sealed interface PathStage {
    /** Where the stream comes from, as the server describes it; [quality] is the server's rating of the source. */
    data class Source(val format: FormatParts?, val providerId: String, val providerName: String?, val quality: AudioQuality) : PathStage

    /** Music Assistant's own processing; [pcm] is its working format, a float one meaning headroom was kept. */
    data class Server(
        val pcm: FormatParts?,
        val normalization: Normalization?,
        val playbackSpeed: Double,
        val crossfade: CrossfadeMode,
        val overlay: Boolean,
        val dsp: DspDetails?,
    ) : PathStage

    /** What the server sends this speaker, with its own verdict. */
    data class Delivery(val format: FormatParts?, val quality: AudioQuality, val bitPerfect: Boolean?) : PathStage

    /** What this device decodes; null while nothing streams. */
    data class Decoder(val decoded: FormatParts?) : PathStage

    data class Volume(val level: Int, val muted: Boolean) : PathStage

    /**
     * This device's output as it reports it ([output] null when it was not detected; never measured).
     * [matchedByServer]: the stream already arrives as PCM in the output's rate and depth, so the
     * server made the one conversion and this device converts nothing more.
     */
    data class Output(
        val output: OutputFormat?,
        val resampled: Boolean,
        val depthReduced: Boolean,
        val matchedByServer: Boolean,
        val deliveredBitPerfect: Boolean,
    ) : PathStage
}

/**
 * [score] is null when the server's description is missing or incomplete; [deductions] is then empty.
 * [rating] is the server's rating of the delivery (on this device, never [AudioQuality.HI_RES] unless its
 * output is hi-res); [bitPerfect] repeats the server's verdict and, on this device, needs full in-app volume.
 */
data class AudioPath(
    val score: Int?,
    val rating: AudioQuality,
    val bitPerfect: Boolean,
    val stages: List<PathStage>,
    val deductions: List<Deduction>,
    val onThisDevice: Boolean,
)

internal fun outputFor(chain: AudioProcessing?, speakerId: String, leaderId: String): OutputDetails? {
    val outputs = chain?.outputs.orEmpty()
    return outputs.firstOrNull { speakerId in it.playerIds } ?: outputs.firstOrNull { leaderId in it.playerIds }
}

internal fun capForThisDevice(quality: AudioQuality, local: LocalStage?, source: AudioFormat?, delivered: AudioFormat?): AudioQuality {
    if (local == null || quality != AudioQuality.HI_RES) return quality
    val output = local.output
    val keepsHiRes = output != null && delivered != null && (
        ((carriedDepth(source, delivered) ?: 0) > CD_DEPTH && (output.bitDepth ?: 0) > CD_DEPTH) ||
            (delivered.sampleRate > CD_MAX_RATE && output.sampleRate > CD_MAX_RATE)
        )
    return if (keepsHiRes) quality else AudioQuality.LOSSLESS
}

fun audioPathOf(
    stream: StreamDetails?,
    speakerId: String,
    leaderId: String,
    local: LocalStage?,
    providers: ProviderNames,
): AudioPath? {
    stream ?: return null
    val chain = stream.audioProcessing
    val sourceQuality = chain?.inputFidelity?.quality?.takeUnless { it == AudioQuality.UNKNOWN }
        ?: stream.audioFormat?.let(::ratingOf)
        ?: AudioQuality.UNKNOWN
    val source = PathStage.Source(stream.audioFormat?.let(::partsOf), stream.provider, providers.nameOf(stream.provider), sourceQuality)
    val output = outputFor(chain, speakerId, leaderId)
        ?: return AudioPath(null, AudioQuality.UNKNOWN, bitPerfect = false, listOf(source), emptyList(), local != null)

    val queue = chain?.queueProcessing
    val delivered = output.outputFormat
    val serverBitPerfect = output.fidelity.bitPerfect == true
    val outputStage = local?.let { outputStageOf(it, stream.audioFormat, delivered ?: it.decoded?.asFormat(), serverBitPerfect) }
    val stages = listOfNotNull(
        source,
        queue?.let { PathStage.Server(it.pcmFormat?.let(::partsOf), it.normalization, it.playbackSpeed, it.crossfadeMode, it.overlayActive, output.dsp) },
        PathStage.Delivery(delivered?.let(::partsOf), output.fidelity.quality, output.fidelity.bitPerfect),
        local?.let { PathStage.Decoder(it.decoded?.asFormat()?.let(::partsOf)) },
        local?.let { PathStage.Volume(it.volumeLevel, it.muted) },
        outputStage,
    )
    val deductions = deductionsOf(stream.audioFormat, sourceQuality, queue, output, local, outputStage)
    return AudioPath(
        score = deductions?.let { found -> (FULL_SCORE - found.sumOf { it.points }).coerceAtLeast(0) },
        rating = capForThisDevice(output.fidelity.quality, local, stream.audioFormat, delivered),
        bitPerfect = serverBitPerfect && (local == null || local.keepsSamples(outputStage)),
        stages = stages,
        deductions = deductions.orEmpty(),
        onThisDevice = local != null,
    )
}

private fun StreamQualityInfo.asFormat() = AudioFormat(contentType = codec.lowercase(), sampleRate = sampleRate, bitDepth = bitDepth)

private fun LocalStage.keepsSamples(stage: PathStage.Output?) =
    volumeLevel >= FULL_VOLUME && !muted && stage?.resampled != true && stage?.depthReduced != true

private fun outputStageOf(local: LocalStage, source: AudioFormat?, delivered: AudioFormat?, deliveredBitPerfect: Boolean): PathStage.Output {
    val output = local.output
    if (output == null || delivered == null) {
        return PathStage.Output(output, resampled = false, depthReduced = false, matchedByServer = false, deliveredBitPerfect)
    }
    val resampled = output.sampleRate != delivered.sampleRate
    val outputDepth = output.bitDepth
    val carried = carriedDepth(source, delivered)
    val depthReduced = carried != null && outputDepth != null && outputDepth < carried
    val matched = delivered.isPcm && !resampled && outputDepth == delivered.bitDepth
    return PathStage.Output(output, resampled, depthReduced, matched, deliveredBitPerfect)
}

private fun deductionsOf(
    source: AudioFormat?,
    sourceQuality: AudioQuality,
    queue: QueueProcessing?,
    output: OutputDetails,
    local: LocalStage?,
    outputStage: PathStage.Output?,
): List<Deduction>? {
    val delivered = output.outputFormat
    if (source == null || queue == null || delivered == null || delivered.family == CodecFamily.UNKNOWN) return null
    val sourceLossless = source.family == CodecFamily.LOSSLESS
    val sourceDeduction = when (sourceQuality) {
        AudioQuality.LOW -> DeductionReason.LOSSY_SOURCE_LOW
        AudioQuality.STANDARD -> DeductionReason.LOSSY_SOURCE
        AudioQuality.LOSSLESS, AudioQuality.HI_RES -> null
        AudioQuality.UNKNOWN -> return null
    }
    val deliveredLossless = delivered.family == CodecFamily.LOSSLESS
    return listOfNotNull(
        sourceDeduction,
        DeductionReason.LOSSY_DELIVERY.takeIf { sourceLossless && !deliveredLossless },
        DeductionReason.RESAMPLED.takeIf { delivered.sampleRate != source.sampleRate },
        DeductionReason.REDUCED_DEPTH.takeIf { sourceLossless && deliveredLossless && delivered.bitDepth < source.bitDepth },
        DeductionReason.DSP.takeIf { output.dsp?.isActive == true },
        DeductionReason.PLAYBACK_SPEED.takeIf { queue.playbackSpeed != NORMAL_SPEED },
        DeductionReason.NORMALISATION.takeIf { queue.normalization?.isApplied == true },
        DeductionReason.CROSSFADE.takeIf { queue.crossfadeMode in activeCrossfades },
        DeductionReason.IN_APP_VOLUME.takeIf { local != null && local.volumeLevel < FULL_VOLUME },
        DeductionReason.OUTPUT_RESAMPLED.takeIf { outputStage?.resampled == true },
        DeductionReason.OUTPUT_REDUCED_DEPTH.takeIf { outputStage?.depthReduced == true },
    ).map(::Deduction)
}

private val activeCrossfades = setOf(CrossfadeMode.SMART_CROSSFADE, CrossfadeMode.STANDARD_CROSSFADE)

private val DspDetails.isActive: Boolean
    get() = state == DspState.ENABLED && (filters.any { it.enabled } || inputGain != 0.0 || outputGain != 0.0)

/* Live loudness normalisation reports no static gain but rewrites the samples all the same. */
private val Normalization.isApplied: Boolean
    get() = mode == NormalizationMode.DYNAMIC || (appliedGainDb ?: 0.0) != 0.0
