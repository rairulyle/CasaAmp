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
    data class Source(val format: FormatParts?, val providerId: String, val providerName: String?, val quality: AudioQuality) : PathStage

    data class Server(
        val pcm: FormatParts?,
        val normalization: Normalization?,
        val playbackSpeed: Double?,
        val crossfade: CrossfadeMode,
        val overlay: Boolean,
        val dsp: DspDetails?,
    ) : PathStage

    /* `resampledFrom` and `depthReducedFrom` are the source's rate and depth where Music Assistant changed them. */
    data class Delivery(
        val format: FormatParts?,
        val quality: AudioQuality,
        val bitPerfect: Boolean?,
        val resampledFrom: Int? = null,
        val depthReducedFrom: Int? = null,
    ) : PathStage

    data class Decoder(val decoded: FormatParts?) : PathStage

    data class Volume(val level: Int, val muted: Boolean) : PathStage

    /* `reachingRate` and `carriedDepth` are what arrives at the output, which it may change. */
    data class Output(
        val output: OutputFormat?,
        val resampled: Boolean,
        val depthReduced: Boolean,
        val matchedByServer: Boolean,
        val deliveredBitPerfect: Boolean,
        val reachingRate: Int? = null,
        val carriedDepth: Int? = null,
    ) : PathStage
}

/* Why the samples are not known to reach this device's output untouched. */
enum class BitPerfectBreak { OUTPUT_NOT_DETECTED, OUTPUT_RESAMPLES, OUTPUT_REDUCES_DEPTH, OUTPUT_DEPTH_UNREPORTED, VOLUME_BELOW_FULL, MUTED }

/* How intact the audio reaches the output, best first. */
enum class PathVerdict { BIT_PERFECT, EXCELLENT, GOOD, FAIR, POOR }

/* What keeps a path from being bit-perfect, each with the best verdict a path that has it can get. */
sealed interface NotBitPerfectReason {
    val cap: PathVerdict

    data class LossySource(val bitRate: Int?, override val cap: PathVerdict) : NotBitPerfectReason

    data class LossyDelivery(val format: FormatParts?) : NotBitPerfectReason {
        override val cap get() = PathVerdict.FAIR
    }

    data class Resampled(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class ReducedDepth(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class ChannelsChanged(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data object Dsp : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class PlaybackSpeed(val speed: Double) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data object Overlay : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class OutputResampled(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class OutputReducedDepth(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data object Normalisation : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object Crossfade : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data class InAppVolume(val level: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object Muted : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    /* The server does not call its delivery bit-perfect, and nothing it describes says why. */
    data object ServerUnconfirmed : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object OutputNotDetected : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object OutputDepthUnreported : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }
}

fun verdictOf(reasons: List<NotBitPerfectReason>): PathVerdict = reasons.maxOfOrNull { it.cap } ?: PathVerdict.BIT_PERFECT

/* Without a verdict the path cannot be judged, and `reasons` is empty; otherwise they come most significant first. */
data class AudioPath(
    val score: Int?,
    val rating: AudioQuality,
    val bitPerfect: Boolean,
    val stages: List<PathStage>,
    val deductions: List<Deduction>,
    val onThisDevice: Boolean,
    val bitPerfectBreaks: List<BitPerfectBreak> = emptyList(),
    val verdict: PathVerdict? = null,
    val sourceQuality: AudioQuality = AudioQuality.UNKNOWN,
    val reasons: List<NotBitPerfectReason> = emptyList(),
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
    val reaching = delivered ?: local?.decoded?.asFormat()
    val outputStage = local?.let { outputStageOf(it, stream.audioFormat, reaching, serverBitPerfect) }
    val delivery = deliveryStageOf(stream.audioFormat, delivered, output)
    val stages = listOfNotNull(
        source,
        queue?.let { PathStage.Server(it.pcmFormat?.let(::partsOf), it.normalization, it.playbackSpeed, it.crossfadeMode, it.overlayActive, output.dsp) },
        delivery,
        local?.let { PathStage.Decoder(it.decoded?.asFormat()?.let(::partsOf)) },
        local?.let { PathStage.Volume(it.volumeLevel, it.muted) },
        outputStage,
    )
    val deductions = deductionsOf(stream.audioFormat, sourceQuality, queue, output, local, outputStage)
    val reasons = reasonsOf(stream.audioFormat, sourceQuality, queue, output, delivery, local, outputStage)
    val breaks = local?.breaksOf(outputStage).orEmpty()
    return AudioPath(
        score = deductions?.let { found -> (FULL_SCORE - found.sumOf { it.points }).coerceAtLeast(0) },
        rating = capForThisDevice(output.fidelity.quality, local, stream.audioFormat, delivered),
        bitPerfect = serverBitPerfect && breaks.isEmpty(),
        stages = stages,
        deductions = deductions.orEmpty(),
        onThisDevice = local != null,
        bitPerfectBreaks = breaks,
        verdict = reasons?.let(::verdictOf),
        sourceQuality = sourceQuality,
        reasons = reasons.orEmpty(),
    )
}

private fun StreamQualityInfo.asFormat() = AudioFormat(contentType = codec.lowercase(), sampleRate = sampleRate, bitDepth = bitDepth)

private fun deliveryStageOf(source: AudioFormat?, delivered: AudioFormat?, output: OutputDetails): PathStage.Delivery {
    val resampled = source != null && delivered != null && delivered.sampleRate != source.sampleRate
    val reduced = source != null && delivered != null && source.family == CodecFamily.LOSSLESS &&
        delivered.family == CodecFamily.LOSSLESS && delivered.bitDepth < source.bitDepth
    return PathStage.Delivery(
        format = delivered?.let(::partsOf),
        quality = output.fidelity.quality,
        bitPerfect = output.fidelity.bitPerfect,
        resampledFrom = source?.sampleRate?.takeIf { resampled && it > 0 },
        depthReducedFrom = source?.bitDepth?.takeIf { reduced && it > 0 },
    )
}

/* An output that is not seen, or whose depth is not reported under a deeper stream, is not known to keep the samples. */
private fun LocalStage.breaksOf(stage: PathStage.Output?): List<BitPerfectBreak> {
    val output = stage?.output
    return listOfNotNull(
        BitPerfectBreak.OUTPUT_NOT_DETECTED.takeIf { output == null },
        BitPerfectBreak.OUTPUT_RESAMPLES.takeIf { stage?.resampled == true },
        BitPerfectBreak.OUTPUT_REDUCES_DEPTH.takeIf { stage?.depthReduced == true },
        BitPerfectBreak.OUTPUT_DEPTH_UNREPORTED.takeIf { output != null && output.bitDepth == null && (stage.carriedDepth ?: 0) > CD_DEPTH },
        BitPerfectBreak.VOLUME_BELOW_FULL.takeIf { volumeLevel < FULL_VOLUME },
        BitPerfectBreak.MUTED.takeIf { muted },
    )
}

private fun outputStageOf(local: LocalStage, source: AudioFormat?, delivered: AudioFormat?, deliveredBitPerfect: Boolean): PathStage.Output {
    val output = local.output
    val reachingRate = delivered?.sampleRate?.takeIf { it > 0 }
    val carried = delivered?.let { carriedDepth(source, it) }?.takeIf { it > 0 }
    if (output == null || delivered == null) {
        return PathStage.Output(output, resampled = false, depthReduced = false, matchedByServer = false, deliveredBitPerfect, reachingRate, carried)
    }
    val resampled = output.sampleRate != delivered.sampleRate
    val outputDepth = output.bitDepth
    val depthReduced = carried != null && outputDepth != null && outputDepth < carried
    val matched = delivered.isPcm && !resampled && outputDepth == delivered.bitDepth
    return PathStage.Output(output, resampled, depthReduced, matched, deliveredBitPerfect, reachingRate, carried)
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
        DeductionReason.PLAYBACK_SPEED.takeIf { (queue.playbackSpeed ?: NORMAL_SPEED) != NORMAL_SPEED },
        DeductionReason.NORMALISATION.takeIf { queue.normalization?.isApplied == true },
        DeductionReason.CROSSFADE.takeIf { queue.crossfadeMode in activeCrossfades },
        DeductionReason.IN_APP_VOLUME.takeIf { local != null && local.volumeLevel < FULL_VOLUME },
        DeductionReason.OUTPUT_RESAMPLED.takeIf { outputStage?.resampled == true },
        DeductionReason.OUTPUT_REDUCED_DEPTH.takeIf { outputStage?.depthReduced == true },
    ).map(::Deduction)
}

private fun reasonsOf(
    source: AudioFormat?,
    sourceQuality: AudioQuality,
    queue: QueueProcessing?,
    output: OutputDetails,
    delivery: PathStage.Delivery,
    local: LocalStage?,
    outputStage: PathStage.Output?,
): List<NotBitPerfectReason>? {
    val delivered = output.outputFormat
    if (source == null || queue == null || delivered == null || delivered.family == CodecFamily.UNKNOWN) return null
    val lossySource = when (sourceQuality) {
        AudioQuality.LOW -> PathVerdict.POOR
        AudioQuality.STANDARD -> PathVerdict.FAIR
        AudioQuality.LOSSLESS, AudioQuality.HI_RES -> null
        AudioQuality.UNKNOWN -> return null
    }?.let { NotBitPerfectReason.LossySource(partsOf(source)?.bitRate, it) }
    val speed = queue.playbackSpeed ?: NORMAL_SPEED
    val upToDelivery = listOfNotNull(
        lossySource,
        NotBitPerfectReason.LossyDelivery(delivery.format).takeIf { source.family == CodecFamily.LOSSLESS && delivered.family == CodecFamily.LOSSY },
        change(delivery.resampledFrom, delivery.format?.sampleRate, NotBitPerfectReason::Resampled),
        change(delivery.depthReducedFrom, delivery.format?.bitDepth, NotBitPerfectReason::ReducedDepth),
        NotBitPerfectReason.ChannelsChanged(source.channels, delivered.channels).takeIf { source.channels != delivered.channels },
        NotBitPerfectReason.Dsp.takeIf { output.dsp?.isActive == true },
        NotBitPerfectReason.PlaybackSpeed(speed).takeIf { speed != NORMAL_SPEED },
        NotBitPerfectReason.Overlay.takeIf { queue.overlayActive },
        NotBitPerfectReason.Normalisation.takeIf { queue.normalization?.isApplied == true },
        NotBitPerfectReason.Crossfade.takeIf { queue.crossfadeMode in activeCrossfades },
    ).ifEmpty { listOfNotNull(NotBitPerfectReason.ServerUnconfirmed.takeIf { output.fidelity.bitPerfect != true }) }
    return (upToDelivery + local?.reasonsOf(outputStage).orEmpty()).sortedByDescending { it.cap }
}

private fun <T> change(from: Int?, to: Int?, reason: (Int, Int) -> T): T? = if (from == null || to == null) null else reason(from, to)

/* An output that is not seen, or whose depth is not reported under a deeper stream, is not known to keep the samples. */
private fun LocalStage.reasonsOf(stage: PathStage.Output?): List<NotBitPerfectReason> = listOfNotNull(
    change(stage?.reachingRate, output?.sampleRate, NotBitPerfectReason::OutputResampled).takeIf { stage?.resampled == true },
    change(stage?.carriedDepth, output?.bitDepth, NotBitPerfectReason::OutputReducedDepth).takeIf { stage?.depthReduced == true },
    NotBitPerfectReason.InAppVolume(volumeLevel).takeIf { volumeLevel < FULL_VOLUME },
    NotBitPerfectReason.Muted.takeIf { muted },
    NotBitPerfectReason.OutputNotDetected.takeIf { output == null },
    NotBitPerfectReason.OutputDepthUnreported.takeIf { output != null && output.bitDepth == null && (stage?.carriedDepth ?: 0) > CD_DEPTH },
)

private val activeCrossfades = setOf(CrossfadeMode.SMART_CROSSFADE, CrossfadeMode.STANDARD_CROSSFADE)

private val DspDetails.isActive: Boolean
    get() = state == DspState.ENABLED && (filters.any { it.enabled } || inputGain != 0.0 || outputGain != 0.0)

/* Live loudness normalisation reports no static gain but rewrites the samples all the same. */
private val Normalization.isApplied: Boolean
    get() = mode == NormalizationMode.DYNAMIC || (appliedGainDb ?: 0.0) != 0.0
