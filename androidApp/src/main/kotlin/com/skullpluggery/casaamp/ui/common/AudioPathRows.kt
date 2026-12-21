package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.BitPerfectBreak
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import java.util.Locale

private const val DASH = "\u2014"
private const val ARROW = " \u2192 "

enum class StageKind { SOURCE, SERVER, DELIVERY, DECODER, VOLUME, OUTPUT }

data class PathFactRow(val label: String, val value: String)

data class PathStageRows(val kind: StageKind, val heading: String, val facts: List<PathFactRow>, val note: String? = null)

data class PathSheet(
    val score: String,
    val rating: String,
    val verdict: String?,
    val stages: List<PathStageRows>,
    val deductions: List<PathFactRow>,
    val closing: String,
)

fun pathSheetOf(path: AudioPath, s: Strings): PathSheet = PathSheet(
    score = path.score?.toString() ?: DASH,
    rating = s.get(ratingWords(if (path.score == null) AudioQuality.UNKNOWN else path.rating)),
    verdict = verdictOf(path, s),
    stages = path.stages.map { stageRows(it, s) },
    deductions = path.deductions.map { PathFactRow(s.get(deductionText(it.reason)), points(it.points)) },
    closing = s.get(if (path.onThisDevice) R.string.audio_path_closing_device else R.string.audio_path_closing_speaker),
)

@StringRes
fun breakText(reason: BitPerfectBreak): Int = when (reason) {
    BitPerfectBreak.OUTPUT_NOT_DETECTED -> R.string.audio_path_after_not_detected
    BitPerfectBreak.OUTPUT_RESAMPLES -> R.string.audio_path_after_resampled
    BitPerfectBreak.OUTPUT_REDUCES_DEPTH -> R.string.audio_path_after_reduced_depth
    BitPerfectBreak.OUTPUT_DEPTH_UNREPORTED -> R.string.audio_path_after_depth_unreported
    BitPerfectBreak.VOLUME_BELOW_FULL -> R.string.audio_path_after_volume
    BitPerfectBreak.MUTED -> R.string.audio_path_after_muted
}

/* Without a score the summary says there is not enough information, so it claims nothing beside it. */
private fun verdictOf(path: AudioPath, s: Strings): String? {
    if (path.bitPerfect) return s.get(R.string.audio_path_bit_perfect).takeIf { path.score != null }
    val delivered = path.stages.any { it is PathStage.Output && it.deliveredBitPerfect }
    if (!delivered || path.bitPerfectBreaks.isEmpty()) return null
    return s.get(R.string.audio_path_delivered_bit_perfect_then, path.bitPerfectBreaks.joinToString(", ") { s.get(breakText(it)) })
}

private fun stageRows(stage: PathStage, s: Strings): PathStageRows = when (stage) {
    is PathStage.Source -> PathStageRows(
        StageKind.SOURCE,
        s.get(R.string.audio_stage_source),
        listOfNotNull(
            PathFactRow(s.get(R.string.audio_fact_format), stage.format?.let { formatText(it, s) } ?: DASH),
            stage.providerName?.let { PathFactRow(s.get(R.string.audio_fact_from), it) },
            PathFactRow(s.get(R.string.audio_fact_quality), quality(stage.quality, s)),
        ),
    )
    is PathStage.Server -> PathStageRows(
        StageKind.SERVER,
        s.get(R.string.audio_stage_server),
        listOfNotNull(
            PathFactRow(s.get(R.string.audio_fact_processing), stage.pcm?.let { formatText(it, s) } ?: DASH),
            PathFactRow(s.get(R.string.audio_fact_normalisation), normalisation(stage.normalization, s)),
            PathFactRow(s.get(R.string.audio_fact_crossfade), crossfadeText(stage.crossfade)?.let { s.get(it) } ?: DASH),
            PathFactRow(
                s.get(R.string.audio_fact_speed),
                stage.playbackSpeed?.let { s.get(R.string.audio_speed, String.format(Locale.ROOT, "%.2f", it).trimEnd('0').trimEnd('.')) } ?: DASH,
            ),
            PathFactRow(s.get(R.string.audio_fact_overlay), s.get(R.string.audio_overlay_on)).takeIf { stage.overlay },
            PathFactRow(s.get(R.string.audio_fact_dsp), dsp(stage.dsp, s)),
        ),
    )
    is PathStage.Delivery -> PathStageRows(
        StageKind.DELIVERY,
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
        StageKind.DECODER,
        s.get(R.string.audio_stage_decoder),
        listOf(PathFactRow(s.get(R.string.audio_fact_decodes), stage.decoded?.let { formatText(it, s) } ?: DASH)),
    )
    is PathStage.Volume -> PathStageRows(
        StageKind.VOLUME,
        s.get(R.string.audio_stage_volume),
        listOf(PathFactRow(s.get(R.string.audio_fact_volume), if (stage.muted) s.get(R.string.audio_muted) else s.get(R.string.audio_percent, stage.level))),
    )
    is PathStage.Output -> {
        val output = stage.output
        PathStageRows(
            StageKind.OUTPUT,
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

private fun quality(quality: AudioQuality, s: Strings) = if (quality == AudioQuality.UNKNOWN) DASH else s.get(ratingWords(quality))

private fun rateChange(from: Int?, to: Int?, s: Strings): PathFactRow? {
    if (from == null || to == null) return null
    return PathFactRow(s.get(R.string.audio_fact_resampled), s.get(R.string.audio_khz, kiloHertz(from)) + ARROW + s.get(R.string.audio_khz, kiloHertz(to)))
}

private fun depthChange(from: Int?, to: Int?, s: Strings): PathFactRow? {
    if (from == null || to == null) return null
    return PathFactRow(s.get(R.string.audio_fact_depth_reduced), s.get(R.string.audio_bits, from) + ARROW + s.get(R.string.audio_bits, to))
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
