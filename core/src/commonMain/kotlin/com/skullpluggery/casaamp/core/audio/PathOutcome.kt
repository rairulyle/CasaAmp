package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioQuality

/* Where the music first loses what cannot be brought back. */
internal enum class LossyStep { SOURCE, DELIVERY, BLUETOOTH }

/* The one decision whether what is heard is lossy: a path with such a step has no badge, and its outcome says which step it is. */
internal fun lossyStepOf(source: AudioFormat?, sourceQuality: AudioQuality, delivered: AudioFormat?, local: LocalStage?): LossyStep? = when {
    source?.family == CodecFamily.LOSSY || lossyCapOf(sourceQuality) != null -> LossyStep.SOURCE
    delivered?.family == CodecFamily.LOSSY -> LossyStep.DELIVERY
    local?.isBluetooth == true -> LossyStep.BLUETOOTH
    else -> null
}

/* What is left of the music where the path ends: the lossless ones, then the lossy ones, each further from the source. */
enum class PathOutcome {
    BIT_PERFECT,

    /* Nothing is known to be changed but the timing, or something could not be confirmed, as ever on this device. */
    LOSSLESS,

    /* The rate, the depth and the channels are the source's, the samples are not. */
    ADJUSTED,
    CONVERTED,
    LOSSY_SOURCE,
    LOSSY_DELIVERY,
    LOSSY_BLUETOOTH,

    /* The source is lossless, and the way it takes is not described. */
    LOSSLESS_SOURCE,
    UNKNOWN,
}

/* `reasons` is null where the path cannot be judged. Between the lossless outcomes, the change that goes furthest decides. */
internal fun outcomeOf(
    lossyAt: LossyStep?,
    reasons: List<NotBitPerfectReason>?,
    sourceQuality: AudioQuality,
    onThisDevice: Boolean = false,
): PathOutcome = when (lossyAt) {
    LossyStep.SOURCE -> PathOutcome.LOSSY_SOURCE
    LossyStep.DELIVERY -> PathOutcome.LOSSY_DELIVERY
    LossyStep.BLUETOOTH -> PathOutcome.LOSSY_BLUETOOTH
    null -> when {
        reasons != null -> reasons.maxOfOrNull { it.outcome } ?: if (onThisDevice) PathOutcome.LOSSLESS else PathOutcome.BIT_PERFECT
        tierOf(sourceQuality) != null -> PathOutcome.LOSSLESS_SOURCE
        else -> PathOutcome.UNKNOWN
    }
}

internal val NotBitPerfectReason.outcome: PathOutcome
    get() = when (this) {
        is NotBitPerfectReason.Resampled, is NotBitPerfectReason.ReducedDepth, is NotBitPerfectReason.ChannelsChanged,
        is NotBitPerfectReason.ChannelRouting, is NotBitPerfectReason.OutputResampled, is NotBitPerfectReason.OutputReducedDepth,
        -> PathOutcome.CONVERTED
        NotBitPerfectReason.Dsp, is NotBitPerfectReason.PlaybackSpeed, NotBitPerfectReason.Overlay, NotBitPerfectReason.Normalisation,
        NotBitPerfectReason.Crossfade, NotBitPerfectReason.VoiceOver, is NotBitPerfectReason.InAppVolume, NotBitPerfectReason.Muted,
        -> PathOutcome.ADJUSTED
        NotBitPerfectReason.ServerUnconfirmed, NotBitPerfectReason.OutputNotDetected, NotBitPerfectReason.TimingAdjusted,
        -> PathOutcome.LOSSLESS
        is NotBitPerfectReason.LossySource -> PathOutcome.LOSSY_SOURCE
        is NotBitPerfectReason.LossyDelivery -> PathOutcome.LOSSY_DELIVERY
        NotBitPerfectReason.Bluetooth -> PathOutcome.LOSSY_BLUETOOTH
    }
