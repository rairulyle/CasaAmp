package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathPlace
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.isLossy
import com.skullpluggery.casaamp.core.audio.tierOf
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.detailsLine
import java.util.Locale
import kotlin.reflect.KClass

private const val ARROW = " \u2192 "
private const val STEREO = 2

/* What kind of quality something has: a tier shows as its badge, lossy as its word. */
sealed interface QualityClass {
    data class Badge(val tier: QualityTier) : QualityClass
    data class Word(val text: String) : QualityClass
}

sealed interface PathFactRow {
    val label: String

    data class Words(override val label: String, val value: String) : PathFactRow
    data class Quality(override val label: String, val value: QualityClass) : PathFactRow
}

data class PathStageRows(val heading: String, val facts: List<PathFactRow>)

/* `cost` is the stars this change takes off. `kind` stays the same as its text goes from one volume or rate to another. */
data class PathChange(val kind: KClass<out NotBitPerfectReason>, val text: String, val cost: Double, val fix: PathFixAction? = null)

data class PathFixAction(val label: String, val fix: PathFix)

/* `stars` is null where the path cannot be judged. `settings` opens this device's audio settings, unless a change already does. */
data class PathSheet(
    val verdict: String,
    val subtitle: String?,
    val stars: Double?,
    val changes: List<PathChange>,
    val stages: List<PathStageRows>,
    val settings: PathFixAction?,
)

/* A stage says only what neither `changes` nor another stage says, and is left out when that is nothing. */
fun pathSheetOf(path: AudioPath, s: Strings, fixes: Map<NotBitPerfectReason, PathFix> = emptyMap()): PathSheet = PathSheet(
    verdict = s.get(path.verdict?.let(::verdictText) ?: R.string.audio_verdict_unknown),
    subtitle = path.verdict?.let { subtitleText(path.limitedAt, s) },
    stars = path.stars,
    changes = path.reasons.zip(path.starCosts) { reason, cost ->
        PathChange(reason::class, reasonText(reason, s), cost, fix = fixes[reason]?.let { PathFixAction(fixText(it, s), it) })
    },
    stages = path.stages.map { stageRows(it, path, s) }.filter { it.facts.isNotEmpty() },
    settings = PathFixAction(s.get(R.string.audio_path_settings), PathFix.StreamFormat).takeIf { path.onThisDevice && PathFix.MatchOutput !in fixes.values },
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

private fun subtitleText(places: List<PathPlace>, s: Strings): String {
    val names = places.map { s.get(placeText(it)) }.ifEmpty { listOf(s.get(R.string.audio_place_dac)) }
    return s.get(
        if (places.any { it.isLossy }) R.string.audio_limited_by else R.string.audio_handled_by,
        names.reduce { first, second -> s.get(R.string.audio_two_places, first, second) },
    )
}

@StringRes
private fun placeText(place: PathPlace): Int = when (place) {
    PathPlace.SOURCE -> R.string.audio_place_source
    PathPlace.SERVER -> R.string.audio_stage_server
    PathPlace.DELIVERY -> R.string.audio_place_delivery
    PathPlace.DEVICE -> R.string.audio_place_device
}

private fun qualityClass(quality: AudioQuality, s: Strings): QualityClass? = when {
    quality == AudioQuality.UNKNOWN -> null
    else -> tierOf(quality)?.let(QualityClass::Badge) ?: QualityClass.Word(s.get(R.string.audio_quality_lossy))
}

/* One short line each. What happens at this device's output starts with "Output"; the rest is Music Assistant's doing. */
fun reasonText(reason: NotBitPerfectReason, s: Strings): String = when (reason) {
    is NotBitPerfectReason.LossySource ->
        listOfNotNull(s.get(R.string.audio_reason_lossy_source), reason.bitRate?.let { s.get(R.string.audio_kbps, it) }).joinToString(DETAIL_SEPARATOR)
    is NotBitPerfectReason.LossyDelivery ->
        listOfNotNull(s.get(R.string.audio_reason_lossy_delivery), reason.format?.let { codecAndBitRate(it, s) }).joinToString(DETAIL_SEPARATOR)
    is NotBitPerfectReason.Resampled -> rates(reason.from, reason.to, s)
    is NotBitPerfectReason.ReducedDepth -> depths(reason.from, reason.to, s)
    is NotBitPerfectReason.ChannelsChanged ->
        if (reason.to == 1) s.get(R.string.audio_reason_mono) else s.get(R.string.audio_reason_channels, "${reason.from}$ARROW${reason.to}")
    is NotBitPerfectReason.ChannelRouting -> when (reason.channel) {
        LEFT -> s.get(R.string.audio_reason_source_channel, s.get(R.string.audio_channel_left))
        RIGHT -> s.get(R.string.audio_reason_source_channel, s.get(R.string.audio_channel_right))
        BOTH -> s.get(R.string.audio_reason_mixed_to_mono)
        else -> s.get(R.string.audio_reason_source_channel, reason.channel)
    }
    NotBitPerfectReason.Dsp -> s.get(R.string.audio_dsp)
    is NotBitPerfectReason.PlaybackSpeed -> s.get(R.string.audio_reason_speed, shortNumber(reason.speed))
    NotBitPerfectReason.Overlay -> s.get(R.string.audio_reason_overlay)
    is NotBitPerfectReason.OutputResampled -> s.get(R.string.audio_reason_output, rates(reason.from, reason.to, s))
    is NotBitPerfectReason.OutputReducedDepth -> s.get(R.string.audio_reason_output, depths(reason.from, reason.to, s))
    NotBitPerfectReason.Bluetooth -> s.get(R.string.audio_route_bluetooth)
    NotBitPerfectReason.Normalisation -> s.get(R.string.audio_normalisation)
    NotBitPerfectReason.Crossfade -> s.get(R.string.audio_crossfade)
    NotBitPerfectReason.VoiceOver -> s.get(R.string.audio_reason_voice_over)
    is NotBitPerfectReason.InAppVolume -> s.get(R.string.audio_reason_volume, reason.level)
    NotBitPerfectReason.Muted -> s.get(R.string.audio_reason_muted)
    NotBitPerfectReason.ServerUnconfirmed -> s.get(R.string.audio_reason_server_unconfirmed)
    NotBitPerfectReason.OutputNotDetected -> s.get(R.string.audio_reason_output_not_detected)
    NotBitPerfectReason.TimingAdjusted -> s.get(R.string.audio_reason_timing_adjusted)
}

fun shortNumber(value: Double): String = String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')

private fun fixText(fix: PathFix, s: Strings): String = when (fix) {
    PathFix.MatchOutput, PathFix.StreamFormat -> s.get(R.string.audio_fix_open_settings, s.get(R.string.settings_category_this_device))
    is PathFix.Server -> s.get(
        when (fix.setting) {
            ServerSetting.NORMALISATION -> R.string.audio_fix_normalisation
            ServerSetting.DSP -> R.string.audio_fix_dsp
            ServerSetting.CROSSFADE -> R.string.audio_fix_crossfade
            ServerSetting.SPEED -> R.string.audio_fix_speed
            ServerSetting.AMBIENT_SOUND -> R.string.audio_fix_ambient_sound
        },
        fix.playerName,
    )
}

private fun stageRows(stage: PathStage, path: AudioPath, s: Strings): PathStageRows {
    /* A judged path has a lossy format's bit rate among its changes. */
    val formatRow = { format: FormatParts? ->
        format?.let { PathFactRow.Words(s.get(R.string.audio_fact_format), formatText(if (path.verdict == null) it else it.copy(bitRate = null), s)) }
    }
    val sourceName = path.stages.firstNotNullOfOrNull { (it as? PathStage.Source)?.provider?.name } ?: s.get(R.string.audio_place_source)
    val words = { label: Int, value: String -> PathFactRow.Words(s.get(label), value) }
    return when (stage) {
        is PathStage.Source -> PathStageRows(
            s.get(R.string.audio_stage_source),
            listOfNotNull(
                formatRow(stage.format),
                stage.channels?.takeUnless { channels -> channels == STEREO || path.reasons.any { it is NotBitPerfectReason.ChannelsChanged } }
                    ?.let { words(R.string.audio_fact_channels, if (it == 1) s.get(R.string.audio_reason_mono) else it.toString()) },
                stage.provider?.let { PathFactRow.Words(s.get(R.string.audio_fact_from), it.name) },
                qualityRow(stage.quality, s),
            ),
        )
        is PathStage.Server -> PathStageRows(
            s.get(R.string.audio_stage_server),
            listOfNotNull(
                formatRow(stage.pcm),
                normalisation(stage.normalization, sourceName, s)?.let { PathFactRow.Words(s.get(R.string.audio_normalisation), it) },
                crossfadeText(stage.crossfade)?.let { PathFactRow.Words(s.get(R.string.audio_crossfade), s.get(it, sourceName)) },
                dsp(stage.dsp, s)?.let { PathFactRow.Words(s.get(R.string.audio_dsp), it) },
            ),
        )
        is PathStage.Delivery -> PathStageRows(
            s.get(R.string.audio_stage_delivery),
            listOfNotNull(
                stage.asked?.let { words(R.string.audio_fact_asked_for, formatText(it, s)) },
                formatRow(stage.format),
                stage.via?.let { words(R.string.audio_fact_via, it) },
                qualityRow(stage.quality, s),
            ),
        )
        is PathStage.Decoder -> PathStageRows(
            s.get(R.string.audio_stage_decoder),
            listOfNotNull(formatRow(stage.decoded.takeUnless { decoded -> path.stages.any { it is PathStage.Delivery && it.format == decoded } })),
        )
        /* Any volume but the full one is among the changes. */
        is PathStage.Volume -> PathStageRows(s.get(R.string.audio_stage_volume), emptyList())
        is PathStage.Output -> PathStageRows(s.get(R.string.audio_stage_output), stage.output?.let { outputRows(it, path, s) }.orEmpty())
        is PathStage.Speaker -> PathStageRows(s.get(R.string.audio_stage_output), listOf(words(R.string.audio_fact_speaker, stage.name)))
    }
}

/* Some systems name the device after its connection. Where the output does not report its depth, what it is given is said instead. */
private fun outputRows(output: OutputFormat, path: AudioPath, s: Strings): List<PathFactRow> {
    val device = output.device
    val route = device?.route?.let { s.get(routeText(it)) }
    val given = path.stages.firstNotNullOfOrNull { (it as? PathStage.Decoder)?.decoded }?.takeIf { output.bitDepth == null && it.bitDepth != null }
    return listOfNotNull(
        device?.name?.takeUnless { it.equals(route, ignoreCase = true) }?.let { R.string.audio_fact_device to it },
        route?.takeUnless { NotBitPerfectReason.Bluetooth in path.reasons }?.let { R.string.audio_fact_connection to it },
        given?.let { depthAndRate(it.bitDepth, it.sampleRate, s) }?.let { R.string.audio_fact_receives to it },
        depthAndRate(output.bitDepth, output.sampleRate, s)?.let { R.string.audio_fact_running_at to it },
        depthAndRate(device?.maxBitDepth, device?.maxSampleRate, s)?.let { R.string.audio_fact_supports to it },
    ).map { (label, value) -> PathFactRow.Words(s.get(label), value) }
}

/* Without the device's own name, which people choose: a diagnostics report shows this line. */
internal fun outputLine(output: OutputFormat, s: Strings): String =
    detailsLine(output.device?.route?.let { s.get(routeText(it)) }, depthAndRate(output.bitDepth, output.sampleRate, s))

private fun depthAndRate(bitDepth: Int?, sampleRate: Int?, s: Strings): String? =
    listOfNotNull(sampleRate?.let { s.get(R.string.audio_khz, kiloHertz(it)) }, bitDepth?.let { s.get(R.string.audio_bits, it) })
        .joinToString(DETAIL_SEPARATOR).ifEmpty { null }

@StringRes
private fun routeText(route: OutputRoute): Int = when (route) {
    OutputRoute.HDMI -> R.string.audio_route_hdmi
    OutputRoute.HDMI_ARC -> R.string.audio_route_hdmi_arc
    OutputRoute.HDMI_EARC -> R.string.audio_route_hdmi_earc
    OutputRoute.USB -> R.string.audio_route_usb
    OutputRoute.BLUETOOTH -> R.string.audio_route_bluetooth
    OutputRoute.DIGITAL -> R.string.audio_route_digital
    OutputRoute.ANALOG -> R.string.audio_route_analog
    OutputRoute.HEADPHONES -> R.string.audio_route_headphones
    OutputRoute.BUILT_IN -> R.string.audio_route_built_in
}

private fun qualityRow(quality: AudioQuality, s: Strings): PathFactRow? =
    qualityClass(quality, s)?.let { PathFactRow.Quality(s.get(R.string.audio_fact_quality), it) }

private fun codecAndBitRate(format: FormatParts, s: Strings) = listOfNotNull(format.codec, format.bitRate?.let { s.get(R.string.audio_kbps, it) }).joinToString(" ")

private fun rates(from: Int, to: Int, s: Strings) = s.get(R.string.audio_khz, kiloHertz(from) + ARROW + kiloHertz(to))

private fun depths(from: Int, to: Int, s: Strings) = "$from$ARROW${s.get(R.string.audio_bits, to)}"

/* The server leaves normalisation out both when it is off and when its mode is unknown. */
private fun normalisation(normalization: Normalization?, sourceName: String, s: Strings): String? {
    val mode = normalization?.mode?.let(::normalisationText)?.let { s.get(it, sourceName) } ?: return null
    val gain = normalization.appliedGainDb?.takeIf { normalization.mode != NormalizationMode.SOURCE } ?: return mode
    return listOf(mode, s.get(R.string.audio_decibels, signedDecibels(gain))).joinToString(DETAIL_SEPARATOR)
}

private fun dsp(dsp: DspDetails?, s: Strings): String? = when (dsp?.state) {
    DspState.DISABLED_BY_UNSUPPORTED_GROUP -> s.get(R.string.audio_dsp_unavailable_in_group)
    DspState.ENABLED -> {
        val filters = dsp.filters.filter { it.enabled }.map { s.get(filterText(it.type)) }
        val gains = listOf(R.string.audio_dsp_input_gain to dsp.inputGain, R.string.audio_dsp_output_gain to dsp.outputGain)
            .filter { (_, gain) -> gain != 0.0 }
            .map { (label, gain) -> s.get(label, signedDecibels(gain)) }
        (filters + gains).joinToString(", ").ifEmpty { null }
    }
    DspState.DISABLED, DspState.UNKNOWN, null -> null
}
