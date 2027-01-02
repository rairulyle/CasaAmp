package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.MeasurementSource
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.providers.ProviderSource
import kotlin.math.ceil

private const val FULL_VOLUME = 100
private const val NORMAL_SPEED = 1.0

/** The device's own volume for music, which comes after the app's: 0 to 100. */
data class SystemVolume(val level: Int, val muted: Boolean) {
    companion object {
        val FULL = SystemVolume(FULL_VOLUME, muted = false)
    }
}

/* `volumeLevel` and `muted` are the app's own; what is heard has gone through `system` too. */
data class LocalStage(
    val decoded: StreamQualityInfo?,
    val output: OutputFormat?,
    val volumeLevel: Int,
    val muted: Boolean,
    val asked: SpeakerRequest? = null,
    /* Whether its player alters samples now to stay in time, which it mostly does only beside other speakers. */
    val timingAdjusted: Boolean = false,
    val system: SystemVolume = SystemVolume.FULL,
) {
    internal val heardVolume: PathStage.Volume = PathStage.Volume(
        level = (volumeLevel * system.level / FULL_VOLUME).coerceAtLeast(minOf(volumeLevel, system.level, 1)),
        muted = muted || system.muted,
    )
}

sealed interface PathStage {
    /* `loudness` and `albumLoudness` are in LUFS, as the server measured them; `size` is in bytes, `duration` in seconds. */
    data class Source(
        val format: FormatParts?,
        val channels: Int?,
        val provider: ProviderSource?,
        val quality: AudioQuality,
        val loudness: Double? = null,
        val albumLoudness: Double? = null,
        val size: Double? = null,
        val duration: Double? = null,
    ) : PathStage

    data class Server(
        val pcm: FormatParts?,
        val normalization: Normalization?,
        val playbackSpeed: Double?,
        val crossfade: CrossfadeMode,
        val overlay: Boolean,
        val dsp: DspDetails?,
        val sourceChannel: String? = null,
    ) : PathStage

    /* `resampledFrom` and `depthReducedFrom` are the source's rate and depth where Music Assistant changed them. */
    data class Delivery(
        val format: FormatParts?,
        val quality: AudioQuality,
        val bitPerfect: Boolean?,
        val resampledFrom: Int? = null,
        val depthReducedFrom: Int? = null,
        val via: String? = null,
        val asked: FormatParts? = null,
    ) : PathStage

    data class Decoder(val decoded: FormatParts?) : PathStage

    data class Volume(val level: Int, val muted: Boolean) : PathStage

    /* `reachingRate` and `carriedDepth` are what arrives at the output, which it may change. */
    data class Output(
        val output: OutputFormat?,
        val resampled: Boolean,
        val depthReduced: Boolean,
        val matchedByServer: Boolean,
        val reachingRate: Int? = null,
        val carriedDepth: Int? = null,
    ) : PathStage

    /* The end of the path on another speaker, whose own output nothing describes. */
    data class Speaker(val name: String) : PathStage
}

/* How intact the audio reaches the output, best first. */
enum class PathVerdict { BIT_PERFECT, EXCELLENT, GOOD, FAIR, POOR }

val MAX_STARS: Int = PathVerdict.entries.size

private const val FEWEST_STARS = 0.5
private const val FURTHER_CHANGE_COST = 0.5
private const val FURTHER_CHANGES_COST = 1.0

/* What keeps a path from being bit-perfect, each with the best verdict a path with that change alone can get. */
sealed interface NotBitPerfectReason {
    val cap: PathVerdict

    data class LossySource(val bitRate: Int?, override val cap: PathVerdict) : NotBitPerfectReason

    data class LossyDelivery(val format: FormatParts?, override val cap: PathVerdict) : NotBitPerfectReason

    data class Resampled(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class ReducedDepth(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    data class ChannelsChanged(val from: Int, val to: Int) : NotBitPerfectReason {
        override val cap get() = PathVerdict.GOOD
    }

    /* `channel` as the server names it: FL, FR or ALL. */
    data class ChannelRouting(val channel: String) : NotBitPerfectReason {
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

    /* Bluetooth encodes the audio once more and does not say how, so it costs what a lossy delivery of unknown quality does. */
    data object Bluetooth : NotBitPerfectReason {
        override val cap get() = PathVerdict.FAIR
    }

    data object Normalisation : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object Crossfade : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }

    data object VoiceOver : NotBitPerfectReason {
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

    /* This device's own player interpolates, adds or cuts samples to follow the server's clock. */
    data object TimingAdjusted : NotBitPerfectReason {
        override val cap get() = PathVerdict.EXCELLENT
    }
}

/* Where a path is changed, in the order the audio passes. */
enum class PathPlace { SOURCE, SERVER, DELIVERY, DEVICE }

/* The only change made at the source or the delivery is a lossy one. */
val PathPlace.isLossy: Boolean get() = this == PathPlace.SOURCE || this == PathPlace.DELIVERY

val NotBitPerfectReason.place: PathPlace
    get() = when (this) {
        is NotBitPerfectReason.LossySource -> PathPlace.SOURCE
        is NotBitPerfectReason.LossyDelivery -> PathPlace.DELIVERY
        is NotBitPerfectReason.Resampled, is NotBitPerfectReason.ReducedDepth, is NotBitPerfectReason.ChannelsChanged,
        is NotBitPerfectReason.ChannelRouting, NotBitPerfectReason.Dsp, is NotBitPerfectReason.PlaybackSpeed,
        NotBitPerfectReason.Overlay, NotBitPerfectReason.Normalisation, NotBitPerfectReason.Crossfade,
        NotBitPerfectReason.VoiceOver, NotBitPerfectReason.ServerUnconfirmed,
        -> PathPlace.SERVER
        is NotBitPerfectReason.OutputResampled, is NotBitPerfectReason.OutputReducedDepth, is NotBitPerfectReason.InAppVolume,
        NotBitPerfectReason.Bluetooth, NotBitPerfectReason.Muted, NotBitPerfectReason.OutputNotDetected,
        NotBitPerfectReason.TimingAdjusted,
        -> PathPlace.DEVICE
    }

/* The stars each reason takes off, for reasons that come worst first: the first what its cap leaves out, the others
   half a star each until their allowance or the stars run out. The timing comes last and only caps: beside another change
   it costs nothing. */
internal fun starCostsOf(reasons: List<NotBitPerfectReason>): List<Double> {
    val worst = reasons.firstOrNull()?.cap?.ordinal?.toDouble() ?: return emptyList()
    val allowance = minOf(FURTHER_CHANGES_COST, MAX_STARS - FEWEST_STARS - worst)
    return reasons.mapIndexed { place, reason ->
        when {
            place == 0 -> worst
            reason == NotBitPerfectReason.TimingAdjusted || place * FURTHER_CHANGE_COST > allowance -> 0.0
            else -> FURTHER_CHANGE_COST
        }
    }
}

private fun verdictFor(stars: Double): PathVerdict = PathVerdict.entries[MAX_STARS - ceil(stars).toInt()]

/* Without a verdict the path cannot be judged, and `reasons` is empty; otherwise they come most significant first. `line` is
   the path in short, as Now playing and the lists show it, and `outcome` what is left of the music at the end of it. */
data class AudioPath(
    val judged: Boolean,
    val sourceQuality: AudioQuality,
    val stages: List<PathStage>,
    val reasons: List<NotBitPerfectReason>,
    val onThisDevice: Boolean,
    val line: QualityLine? = null,
    val outcome: PathOutcome = PathOutcome.UNKNOWN,
) {
    /* Matches `reasons`; together they are what `stars` misses. */
    val starCosts: List<Double> = starCostsOf(reasons)

    val stars: Double? = if (judged) MAX_STARS - starCosts.sum() else null

    val verdict: PathVerdict? = stars?.let(::verdictFor)

    /* The change that makes the outcome what it is; null where there is none, or the path cannot be judged. */
    val decidedBy: NotBitPerfectReason? get() = reasons.firstOrNull { it.outcome == outcome }
}

/* Music Assistant can go on describing the old format after this device reconnects with another, so where the two disagree
   on whether the stream is lossy, what this device decodes is what plays, and the server's rating of the other is dropped. */
internal fun outputFor(chain: AudioProcessing?, speakerId: String, leaderId: String, local: LocalStage?): OutputDetails? {
    val outputs = chain?.outputs.orEmpty()
    val described = outputs.firstOrNull { speakerId in it.playerIds } ?: outputs.firstOrNull { leaderId in it.playerIds }
    val decoded = local?.decoded?.asFormat()?.takeUnless { it.family == CodecFamily.UNKNOWN } ?: return described
    val agrees = (decoded.family == CodecFamily.LOSSY) == (described?.outputFormat?.family == CodecFamily.LOSSY)
    return if (agrees) described else (described ?: OutputDetails(listOf(speakerId))).copy(outputFormat = decoded, fidelity = AudioFidelity())
}

/* What plays has no lossless rating once anything up to the listener is lossy, whatever the server rates its part. Only the
   source itself, in the lists and at the start of the path, keeps its own. */
internal fun playedQualityOf(rated: AudioQuality, lossyAt: LossyStep?): AudioQuality =
    if (lossyAt != null && tierOf(rated) != null) AudioQuality.UNKNOWN else rated

/* The server's rating of what is sent, or its format's while the server has not rated it. */
internal fun sentQualityOf(output: OutputDetails?, source: AudioFormat?): AudioQuality =
    output?.fidelity?.quality?.takeUnless { it == AudioQuality.UNKNOWN } ?: (output?.outputFormat ?: source)?.let(::ratingOf) ?: AudioQuality.UNKNOWN

/* What is sent, or what this device asks for while nothing describes it. */
internal fun deliveredOf(output: OutputDetails?, source: AudioFormat?, local: LocalStage?): AudioFormat? =
    if (output != null) output.outputFormat else local?.asked?.asFormat(source)

internal val LocalStage.isBluetooth: Boolean get() = output?.device?.route == OutputRoute.BLUETOOTH

/* Hi-res goes only where the output is known to take it away: a depth it does not report counts as kept, and a
   delivery nothing describes as the source, which is what the line shows then. */
internal fun capForThisDevice(quality: AudioQuality, local: LocalStage?, source: AudioFormat?, delivered: AudioFormat?): AudioQuality {
    if (local == null || quality != AudioQuality.HI_RES) return quality
    val output = local.output
    val sent = delivered ?: source
    val keepsHiRes = output != null && sent != null && (
        ((carriedDepth(source, sent) ?: 0) > CD_DEPTH && output.bitDepth.let { it == null || it > CD_DEPTH }) ||
            (sent.sampleRate > CD_MAX_RATE && output.sampleRate > CD_MAX_RATE)
        )
    return if (keepsHiRes) quality else AudioQuality.LOSSLESS
}

/* Of `lastSent` only the line and the outcome tell: the settings on the way may have changed since. */
fun audioPathOf(
    stream: StreamDetails?,
    speakerId: String,
    leaderId: String,
    local: LocalStage?,
    providers: ProviderNames,
    speaker: Player? = null,
    lastSent: OutputDetails? = null,
): AudioPath? {
    stream ?: return null
    val chain = stream.audioProcessing
    val sourceQuality = sourceQualityOf(stream.audioFormat, chain?.inputFidelity?.quality ?: AudioQuality.UNKNOWN)
    val source = sourceStageOf(stream, sourceQuality, providers)
    val line = qualityLineOf(stream, speakerId, leaderId, local, providers, lastSent)
    val output = outputFor(chain, speakerId, leaderId, local)
    val lossyAt = lossyStepOf(stream.audioFormat, sourceQuality, deliveredOf(output ?: lastSent, stream.audioFormat, local), local)
    if (output == null) {
        return AudioPath(judged = false, sourceQuality, listOf(source), reasons = emptyList(), onThisDevice = local != null, line, outcomeOf(lossyAt, null, sourceQuality))
    }

    val queue = chain?.queueProcessing
    val delivered = output.outputFormat
    val reaching = delivered ?: local?.decoded?.asFormat()
    val outputStage = local?.let { outputStageOf(it, stream.audioFormat, reaching) }
    val delivery = deliveryStageOf(stream.audioFormat, delivered, output, lossyAt, local, speaker?.reachedVia)
    val stages = listOfNotNull(
        source,
        queue?.let { PathStage.Server(it.pcmFormat?.let(::partsOf), it.normalization, it.playbackSpeed, it.crossfadeMode, it.overlayActive, output.dsp, output.sourceChannel) },
        delivery,
        local?.let { PathStage.Decoder(it.decoded?.asFormat()?.let(::partsOf)) },
        local?.heardVolume,
        outputStage ?: speaker?.name?.takeIf { it.isNotBlank() }?.let(PathStage::Speaker),
    )
    val reasons = reasonsOf(stream.audioFormat, sourceQuality, queue, output, delivery, local, outputStage)
    return AudioPath(
        judged = reasons != null,
        sourceQuality = sourceQuality,
        stages = stages,
        reasons = reasons.orEmpty(),
        onThisDevice = local != null,
        line = line,
        outcome = outcomeOf(lossyAt, reasons, sourceQuality),
    )
}

private fun sourceStageOf(stream: StreamDetails, quality: AudioQuality, providers: ProviderNames): PathStage.Source {
    val normalization = stream.audioProcessing?.queueProcessing?.normalization
    val measured = { by: MeasurementSource -> normalization?.measuredLufs?.takeIf { normalization.measurementSource == by } }
    return PathStage.Source(
        format = stream.audioFormat?.let(::partsOf),
        channels = stream.audioFormat?.channels?.takeIf { it > 0 },
        provider = providers.sourceOf(stream.provider),
        quality = quality,
        loudness = stream.loudness ?: measured(MeasurementSource.TRACK),
        albumLoudness = stream.albumLoudness ?: measured(MeasurementSource.ALBUM),
        size = stream.size?.takeIf { it > 0 },
        duration = stream.duration?.takeIf { it > 0 },
    )
}

/* The server counts the G.711 telephone codecs as lossless, being named PCM; without a bit rate they rate as what they are. */
internal fun sourceQualityOf(source: AudioFormat?, rated: AudioQuality): AudioQuality = when {
    source?.family == CodecFamily.LOSSY && tierOf(rated) != null -> ratingOf(source).takeUnless { it == AudioQuality.UNKNOWN } ?: AudioQuality.LOW
    rated != AudioQuality.UNKNOWN -> rated
    else -> source?.let(::ratingOf) ?: AudioQuality.UNKNOWN
}

private fun StreamQualityInfo.asFormat() = AudioFormat(contentType = codec.lowercase(), sampleRate = sampleRate, bitDepth = bitDepth)

private fun deliveryStageOf(
    source: AudioFormat?,
    delivered: AudioFormat?,
    output: OutputDetails,
    lossyAt: LossyStep?,
    local: LocalStage?,
    via: String?,
): PathStage.Delivery {
    val resampled = source != null && delivered != null && delivered.sampleRate != source.sampleRate
    val sourceDepth = source?.takeIf { it.family == CodecFamily.LOSSLESS }?.sampleDepth
    val deliveredDepth = delivered?.takeIf { it.family == CodecFamily.LOSSLESS }?.sampleDepth
    val reduced = sourceDepth != null && deliveredDepth != null && deliveredDepth < sourceDepth
    return PathStage.Delivery(
        format = delivered?.let(::partsOf),
        quality = playedQualityOf(sentQualityOf(output, source), lossyAt),
        bitPerfect = output.fidelity.bitPerfect,
        resampledFrom = source?.sampleRate?.takeIf { resampled && it > 0 },
        depthReducedFrom = sourceDepth?.takeIf { reduced && it > 0 },
        via = via,
        asked = local?.asked?.asParts(),
    )
}

private fun outputStageOf(local: LocalStage, source: AudioFormat?, delivered: AudioFormat?): PathStage.Output {
    val output = local.output
    val reachingRate = delivered?.sampleRate?.takeIf { it > 0 }
    val carried = delivered?.let { carriedDepth(source, it) }?.takeIf { it > 0 }
    if (output == null || delivered == null) {
        return PathStage.Output(output, resampled = false, depthReduced = false, matchedByServer = false, reachingRate, carried)
    }
    val resampled = output.sampleRate != delivered.sampleRate
    val outputDepth = output.bitDepth
    val depthReduced = carried != null && outputDepth != null && outputDepth < carried
    val matched = delivered.isPcm && !resampled && outputDepth == delivered.bitDepth
    return PathStage.Output(output, resampled, depthReduced, matched, reachingRate, carried)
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
    if (sourceQuality == AudioQuality.UNKNOWN) return null
    val lossySource = lossyCapOf(sourceQuality)?.let { NotBitPerfectReason.LossySource(partsOf(source)?.bitRate, it) }
    val lossyDelivery = if (delivered.family != CodecFamily.LOSSY) {
        null
    } else {
        val rated = delivery.quality.takeUnless { it == AudioQuality.UNKNOWN } ?: ratingOf(delivered)
        NotBitPerfectReason.LossyDelivery(delivery.format, lossyCapOf(rated) ?: PathVerdict.FAIR)
    }
    val speed = queue.playbackSpeed ?: NORMAL_SPEED
    val upToDelivery = listOfNotNull(
        lossySource,
        lossyDelivery?.takeIf { lossySource == null || delivered.codec != source.codec || it.cap > lossySource.cap },
        change(delivery.resampledFrom, delivery.format?.sampleRate, NotBitPerfectReason::Resampled),
        change(delivery.depthReducedFrom, delivery.format?.bitDepth, NotBitPerfectReason::ReducedDepth),
        output.sourceChannel?.let(NotBitPerfectReason::ChannelRouting)
            ?: NotBitPerfectReason.ChannelsChanged(source.channels, delivered.channels).takeIf { source.channels != delivered.channels },
        NotBitPerfectReason.Dsp.takeIf { output.dsp?.isActive == true },
        NotBitPerfectReason.PlaybackSpeed(speed).takeIf { speed != NORMAL_SPEED },
        NotBitPerfectReason.Overlay.takeIf { queue.overlayActive },
        NotBitPerfectReason.Normalisation.takeIf { queue.normalization?.isApplied == true },
        NotBitPerfectReason.Crossfade.takeIf { queue.crossfadeMode in activeCrossfades },
        NotBitPerfectReason.VoiceOver.takeIf { queue.crossfadeMode == CrossfadeMode.VOICE_OVER },
    ).ifEmpty { listOfNotNull(NotBitPerfectReason.ServerUnconfirmed.takeIf { output.fidelity.bitPerfect != true }) }
    return (upToDelivery + local?.reasonsOf(outputStage).orEmpty()).sortedByDescending { it.cap }
}

internal fun lossyCapOf(quality: AudioQuality): PathVerdict? = when (quality) {
    AudioQuality.LOW -> PathVerdict.POOR
    AudioQuality.STANDARD -> PathVerdict.FAIR
    else -> null
}

private fun <T> change(from: Int?, to: Int?, reason: (Int, Int) -> T): T? = if (from == null || to == null) null else reason(from, to)

/* A depth the output does not report costs nothing: what is not known is not charged for. */
private fun LocalStage.reasonsOf(stage: PathStage.Output?): List<NotBitPerfectReason> = listOfNotNull(
    change(stage?.reachingRate, output?.sampleRate, NotBitPerfectReason::OutputResampled).takeIf { stage?.resampled == true },
    change(stage?.carriedDepth, output?.bitDepth, NotBitPerfectReason::OutputReducedDepth).takeIf { stage?.depthReduced == true },
    NotBitPerfectReason.Bluetooth.takeIf { isBluetooth },
    NotBitPerfectReason.InAppVolume(heardVolume.level).takeIf { heardVolume.level < FULL_VOLUME },
    NotBitPerfectReason.Muted.takeIf { heardVolume.muted },
    NotBitPerfectReason.OutputNotDetected.takeIf { output == null },
    /* Last, so that every other change is charged before it. */
    NotBitPerfectReason.TimingAdjusted.takeIf { timingAdjusted },
)

private val activeCrossfades = setOf(CrossfadeMode.SMART_CROSSFADE, CrossfadeMode.STANDARD_CROSSFADE)

private val DspDetails.isActive: Boolean
    get() = state == DspState.ENABLED && (filters.any { it.enabled } || inputGain != 0.0 || outputGain != 0.0)

/* Live loudness normalisation reports no static gain but rewrites the samples all the same. */
private val Normalization.isApplied: Boolean
    get() = mode == NormalizationMode.DYNAMIC || (appliedGainDb ?: 0.0) != 0.0
