package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import java.util.Locale

private const val DASH = "\u2014"
private const val ARROW = " \u2192 "

data class PathFactRow(val label: String, val value: String)

data class PathStageRows(val heading: String, val facts: List<PathFactRow>, val note: String? = null)

data class PathSheet(
    val verdict: String,
    val source: String?,
    val summary: String?,
    val stages: List<PathStageRows>,
    val reasons: List<String>,
    val closing: String?,
)

fun pathSheetOf(path: AudioPath, s: Strings): PathSheet = PathSheet(
    verdict = path.verdict?.let { s.get(verdictText(it)) } ?: s.get(R.string.audio_rating_unknown),
    source = path.verdict?.let { s.get(sourceText(path.sourceQuality)) },
    summary = s.get(R.string.audio_path_untouched).takeIf { path.verdict == PathVerdict.BIT_PERFECT },
    stages = path.stages.map { stageRows(it, s) },
    reasons = path.reasons.map { reasonText(it, s) },
    closing = s.get(R.string.audio_path_closing_device).takeIf { path.onThisDevice },
)

/* Music Assistant's AudioChannel. */
private const val LEFT = "FL"
private const val RIGHT = "FR"
private const val BOTH = "ALL"

@StringRes
fun verdictText(verdict: PathVerdict): Int = when (verdict) {
    PathVerdict.BIT_PERFECT -> R.string.audio_verdict_bit_perfect
    PathVerdict.EXCELLENT -> R.string.audio_verdict_excellent
    PathVerdict.GOOD -> R.string.audio_verdict_good
    PathVerdict.FAIR -> R.string.audio_verdict_fair
    PathVerdict.POOR -> R.string.audio_verdict_poor
}

@StringRes
private fun sourceText(quality: AudioQuality): Int = when (quality) {
    AudioQuality.HI_RES -> R.string.audio_source_hi_res
    AudioQuality.LOSSLESS -> R.string.audio_source_lossless
    AudioQuality.STANDARD, AudioQuality.LOW -> R.string.audio_source_lossy
    AudioQuality.UNKNOWN -> R.string.audio_rating_unknown
}

fun reasonText(reason: NotBitPerfectReason, s: Strings): String = when (reason) {
    is NotBitPerfectReason.LossySource ->
        reason.bitRate?.let { s.get(R.string.audio_reason_lossy_source_rate, s.get(R.string.audio_kbps, it)) } ?: s.get(R.string.audio_reason_lossy_source)
    is NotBitPerfectReason.LossyDelivery ->
        reason.format?.let { s.get(R.string.audio_reason_lossy_delivery_format, formatText(it, s)) } ?: s.get(R.string.audio_reason_lossy_delivery)
    is NotBitPerfectReason.Resampled -> s.get(R.string.audio_reason_resampled, rates(reason.from, reason.to, s))
    is NotBitPerfectReason.ReducedDepth -> s.get(R.string.audio_reason_reduced_depth, depths(reason.from, reason.to, s))
    is NotBitPerfectReason.ChannelsChanged -> s.get(R.string.audio_reason_channels, "${reason.from}$ARROW${reason.to}")
    is NotBitPerfectReason.ChannelRouting -> when (reason.channel) {
        LEFT -> s.get(R.string.audio_reason_left_only)
        RIGHT -> s.get(R.string.audio_reason_right_only)
        BOTH -> s.get(R.string.audio_reason_mono)
        else -> s.get(R.string.audio_reason_one_channel, reason.channel)
    }
    NotBitPerfectReason.Dsp -> s.get(R.string.audio_reason_dsp)
    is NotBitPerfectReason.PlaybackSpeed -> s.get(R.string.audio_reason_speed, speed(reason.speed, s))
    NotBitPerfectReason.Overlay -> s.get(R.string.audio_reason_overlay)
    is NotBitPerfectReason.OutputResampled -> s.get(R.string.audio_reason_output_resampled, rates(reason.from, reason.to, s))
    is NotBitPerfectReason.OutputReducedDepth -> s.get(R.string.audio_reason_output_reduced_depth, depths(reason.from, reason.to, s))
    NotBitPerfectReason.Normalisation -> s.get(R.string.audio_reason_normalisation)
    NotBitPerfectReason.Crossfade -> s.get(R.string.audio_reason_crossfade)
    NotBitPerfectReason.VoiceOver -> s.get(R.string.audio_reason_voice_over)
    is NotBitPerfectReason.InAppVolume -> s.get(R.string.audio_reason_volume, s.get(R.string.audio_percent, reason.level))
    NotBitPerfectReason.Muted -> s.get(R.string.audio_reason_muted)
    NotBitPerfectReason.ServerUnconfirmed -> s.get(R.string.audio_reason_server_unconfirmed)
    NotBitPerfectReason.OutputNotDetected -> s.get(R.string.audio_reason_output_not_detected)
    NotBitPerfectReason.OutputDepthUnreported -> s.get(R.string.audio_reason_output_depth_unreported)
}

private fun stageRows(stage: PathStage, s: Strings): PathStageRows = when (stage) {
    is PathStage.Source -> PathStageRows(
        s.get(R.string.audio_stage_source),
        listOfNotNull(
            PathFactRow(s.get(R.string.audio_fact_format), stage.format?.let { formatText(it, s) } ?: DASH),
            stage.providerName?.let { PathFactRow(s.get(R.string.audio_fact_from), it) },
            PathFactRow(s.get(R.string.audio_fact_quality), quality(stage.quality, s)),
        ),
    )
    is PathStage.Server -> PathStageRows(
        s.get(R.string.audio_stage_server),
        listOfNotNull(
            PathFactRow(s.get(R.string.audio_fact_processing), stage.pcm?.let { formatText(it, s) } ?: DASH),
            PathFactRow(s.get(R.string.audio_fact_normalisation), normalisation(stage.normalization, s)),
            PathFactRow(s.get(R.string.audio_fact_crossfade), crossfadeText(stage.crossfade)?.let { s.get(it) } ?: DASH),
            PathFactRow(
                s.get(R.string.audio_fact_speed),
                stage.playbackSpeed?.let { speed(it, s) } ?: DASH,
            ),
            PathFactRow(s.get(R.string.audio_fact_overlay), s.get(R.string.audio_overlay_on)).takeIf { stage.overlay },
            PathFactRow(s.get(R.string.audio_fact_dsp), dsp(stage.dsp, s)),
            stage.sourceChannel?.let { PathFactRow(s.get(R.string.audio_fact_channels), channels(it, s)) },
        ),
    )
    is PathStage.Delivery -> PathStageRows(
        s.get(R.string.audio_stage_delivery),
        listOfNotNull(
            PathFactRow(s.get(R.string.audio_fact_format), stage.format?.let { formatText(it, s) } ?: DASH),
            rateChange(stage.resampledFrom, stage.format?.sampleRate, s),
            depthChange(stage.depthReducedFrom, stage.format?.bitDepth, s),
            PathFactRow(s.get(R.string.audio_fact_quality), quality(stage.quality, s)),
            PathFactRow(
                s.get(R.string.audio_fact_bit_perfect),
                when (stage.bitPerfect) {
                    true -> s.get(R.string.audio_yes)
                    false -> s.get(R.string.audio_no)
                    null -> DASH
                },
            ),
        ),
    )
    is PathStage.Decoder -> PathStageRows(
        s.get(R.string.audio_stage_decoder),
        listOf(PathFactRow(s.get(R.string.audio_fact_decodes), stage.decoded?.let { formatText(it, s) } ?: DASH)),
    )
    is PathStage.Volume -> PathStageRows(
        s.get(R.string.audio_stage_volume),
        listOf(PathFactRow(s.get(R.string.audio_fact_volume), if (stage.muted) s.get(R.string.audio_muted) else s.get(R.string.audio_percent, stage.level))),
    )
    is PathStage.Output -> {
        val output = stage.output
        PathStageRows(
            s.get(R.string.audio_stage_output),
            listOfNotNull(
                PathFactRow(
                    s.get(R.string.audio_fact_output),
                    when {
                        output == null -> s.get(R.string.audio_output_not_detected)
                        output.bitDepth == null -> s.get(R.string.audio_output_depth_unreported, kiloHertz(output.sampleRate))
                        else -> s.get(R.string.audio_output_format, kiloHertz(output.sampleRate), output.bitDepth!!)
                    },
                ),
                if (stage.resampled) rateChange(stage.reachingRate, output?.sampleRate, s) else null,
                if (stage.depthReduced) depthChange(stage.carriedDepth, output?.bitDepth, s) else null,
            ),
            note = s.get(R.string.audio_output_matched).takeIf { stage.matchedByServer },
        )
    }
}

private fun channels(channel: String, s: Strings): String = when (channel) {
    LEFT -> s.get(R.string.audio_channels_left)
    RIGHT -> s.get(R.string.audio_channels_right)
    BOTH -> s.get(R.string.audio_channels_mono)
    else -> channel
}

private fun quality(quality: AudioQuality, s: Strings) = if (quality == AudioQuality.UNKNOWN) DASH else s.get(ratingWords(quality))

private fun speed(speed: Double, s: Strings) =
    s.get(R.string.audio_speed, String.format(Locale.ROOT, "%.2f", speed).trimEnd('0').trimEnd('.'))

private fun rates(from: Int, to: Int, s: Strings) = s.get(R.string.audio_khz, kiloHertz(from)) + ARROW + s.get(R.string.audio_khz, kiloHertz(to))

private fun depths(from: Int, to: Int, s: Strings) = s.get(R.string.audio_bits, from) + ARROW + s.get(R.string.audio_bits, to)

private fun rateChange(from: Int?, to: Int?, s: Strings): PathFactRow? {
    if (from == null || to == null) return null
    return PathFactRow(s.get(R.string.audio_fact_resampled), rates(from, to, s))
}

private fun depthChange(from: Int?, to: Int?, s: Strings): PathFactRow? {
    if (from == null || to == null) return null
    return PathFactRow(s.get(R.string.audio_fact_depth_reduced), depths(from, to, s))
}

private fun normalisation(normalization: Normalization?, s: Strings): String {
    /* The server leaves normalisation out both when it is off and when its mode is unknown. */
    normalization ?: return DASH
    val mode = normalisationText(normalization.mode)?.let { s.get(it) } ?: return DASH
    val gain = normalization.appliedGainDb?.takeIf { normalization.mode != NormalizationMode.SOURCE } ?: return mode
    return s.get(R.string.audio_with_gain, mode, signedDecibels(gain))
}

private fun dsp(dsp: DspDetails?, s: Strings): String {
    dsp ?: return DASH
    val state = dspStateText(dsp.state)?.let { s.get(it) } ?: return DASH
    if (dsp.state != DspState.ENABLED) return state
    val effects = dsp.filters.filter { it.enabled }.map { s.get(filterText(it.type)) } +
        listOfNotNull(
            dsp.inputGain.takeIf { it != 0.0 }?.let { s.get(R.string.audio_dsp_input_gain, signedDecibels(it)) },
            dsp.outputGain.takeIf { it != 0.0 }?.let { s.get(R.string.audio_dsp_output_gain, signedDecibels(it)) },
        )
    return if (effects.isEmpty()) s.get(R.string.audio_dsp_no_effect) else effects.joinToString(", ")
}
