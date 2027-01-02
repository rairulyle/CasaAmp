package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PathOutcome
import com.skullpluggery.casaamp.core.audio.PathStage
import com.skullpluggery.casaamp.core.audio.PathVerdict
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.tierOf
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.MeasurementSource
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.detailsLine
import com.skullpluggery.casaamp.core.model.formatTime
import java.util.Locale
import kotlin.reflect.KClass

private const val ARROW = " \u2192 "
private const val STEREO = 2
private const val BYTES_PER_MEGABYTE = 1_000_000.0

/* What kind of quality something has: a tier shows as its badge, lossy as its word. */
sealed interface QualityClass {
    data class Badge(val tier: QualityTier) : QualityClass
    data class Word(val text: String) : QualityClass
}

/* `note` says in small what the value alone does not. */
data class Fact(val label: String, val value: String, val note: String? = null)

/* One step of the path. */
data class PathCard(val title: String, val quality: QualityClass?, val facts: List<Fact>)

/* `cost` is the stars this change takes off. `kind` stays the same as its text goes from one volume or rate to another. */
data class PathChange(val kind: KClass<out NotBitPerfectReason>, val text: String, val cost: Double, val fix: PathFixAction? = null)

data class PathFixAction(val label: String, val fix: PathFix)

/* The first card, of the output: `headline` is what is left of the music at the end of the path, `why` names the step that decides it, and
   `facts` are what is heard and where. `rating` and `stars` are null where the path cannot be judged. */
data class PathSummary(
    val headline: String,
    val why: String,
    val quality: QualityClass?,
    val rating: String?,
    val stars: Double?,
    val facts: List<Fact>,
)

/* `settings` opens this device's audio settings, unless a change already does. */
data class PathSheet(val summary: PathSummary, val changes: List<PathChange>, val cards: List<PathCard>, val settings: PathFixAction?)

/* A card has only the facts that are known, and is left out where that is none. */
fun pathSheetOf(path: AudioPath, s: Strings, fixes: Map<NotBitPerfectReason, PathFix> = emptyMap()): PathSheet = PathSheet(
    summary = PathSummary(
        headline = s.get(outcomeText(path.outcome)),
        why = whyText(path, s),
        quality = path.line?.tier?.let(QualityClass::Badge),
        rating = path.verdict?.let { s.get(verdictText(it)) },
        stars = path.stars,
        facts = heardFacts(path, s) + outputFacts(path, s),
    ),
    changes = path.reasons.zip(path.starCosts) { reason, cost ->
        PathChange(reason::class, reasonText(reason, s), cost, fix = fixes[reason]?.let { PathFixAction(fixText(it, s), it) })
    },
    cards = path.stages.mapNotNull { cardOf(it, path, s) }.filter { it.facts.isNotEmpty() },
    settings = PathFixAction(s.get(R.string.audio_path_settings), PathFix.StreamFormat).takeIf { path.onThisDevice && fixes.values.all { it is PathFix.Server } },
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
fun outcomeText(outcome: PathOutcome): Int = when (outcome) {
    PathOutcome.BIT_PERFECT -> R.string.audio_outcome_bit_perfect
    PathOutcome.LOSSLESS -> R.string.audio_outcome_lossless
    PathOutcome.ADJUSTED -> R.string.audio_outcome_adjusted
    PathOutcome.CONVERTED -> R.string.audio_outcome_converted
    PathOutcome.LOSSY_SOURCE -> R.string.audio_reason_lossy_source
    PathOutcome.LOSSY_DELIVERY -> R.string.audio_outcome_lossy_delivery
    PathOutcome.LOSSY_BLUETOOTH -> R.string.audio_outcome_lossy_bluetooth
    PathOutcome.LOSSLESS_SOURCE -> R.string.audio_outcome_lossless_source
    PathOutcome.UNKNOWN -> R.string.audio_verdict_unknown
}

private inline fun <reified T : PathStage> AudioPath.stage(): T? = stages.firstNotNullOfOrNull { it as? T }

/* The one sentence under the headline. */
private fun whyText(path: AudioPath, s: Strings): String = when (path.outcome) {
    PathOutcome.BIT_PERFECT -> s.get(R.string.audio_why_bit_perfect)
    PathOutcome.LOSSY_SOURCE -> path.stage<PathStage.Source>().let { source ->
        val codec = source?.format?.codec
        val provider = source?.provider?.name
        when {
            codec == null -> s.get(R.string.audio_why_lossy_source)
            provider == null -> s.get(R.string.audio_why_lossy_source_codec, codec)
            else -> s.get(R.string.audio_why_lossy_source_from, codec, provider)
        }
    }
    PathOutcome.LOSSY_DELIVERY -> path.stage<PathStage.Delivery>().let { delivery ->
        val codec = (delivery?.format ?: path.line?.format)?.codec.orEmpty()
        val asked = if (delivery == null) path.onThisDevice else delivery.asked?.codec == codec
        s.get(if (asked) R.string.audio_why_lossy_asked else R.string.audio_why_lossy_delivery, codec)
    }
    PathOutcome.LOSSY_BLUETOOTH -> s.get(R.string.audio_why_lossy_bluetooth)
    PathOutcome.LOSSLESS_SOURCE -> s.get(R.string.audio_why_not_described)
    PathOutcome.UNKNOWN -> s.get(R.string.audio_why_unknown)
    PathOutcome.LOSSLESS, PathOutcome.ADJUSTED, PathOutcome.CONVERTED -> path.decidedBy?.let { whyText(it, s) }.orEmpty()
}

private fun whyText(reason: NotBitPerfectReason, s: Strings): String {
    val rate = { hertz: Int -> s.get(R.string.audio_khz, kiloHertz(hertz)) }
    val depth = { bits: Int -> s.get(R.string.audio_bits, bits) }
    return when (reason) {
        is NotBitPerfectReason.Resampled -> s.get(R.string.audio_why_resampled, rate(reason.from), rate(reason.to))
        is NotBitPerfectReason.ReducedDepth -> s.get(R.string.audio_why_reduced_depth, depth(reason.from), depth(reason.to))
        is NotBitPerfectReason.ChannelsChanged -> s.get(R.string.audio_why_channels, reason.from, reason.to)
        is NotBitPerfectReason.ChannelRouting -> s.get(
            when (reason.channel) {
                LEFT -> R.string.audio_why_left
                RIGHT -> R.string.audio_why_right
                BOTH -> R.string.audio_why_mixed_to_mono
                else -> R.string.audio_why_one_channel
            },
        )
        is NotBitPerfectReason.OutputResampled -> s.get(R.string.audio_why_output_resampled, rate(reason.from), rate(reason.to))
        is NotBitPerfectReason.OutputReducedDepth -> s.get(R.string.audio_why_output_reduced_depth, depth(reason.from), depth(reason.to))
        NotBitPerfectReason.Dsp -> s.get(R.string.audio_why_dsp)
        is NotBitPerfectReason.PlaybackSpeed -> s.get(R.string.audio_why_speed, shortNumber(reason.speed))
        NotBitPerfectReason.Overlay -> s.get(R.string.audio_why_overlay)
        NotBitPerfectReason.Normalisation -> s.get(R.string.audio_why_loudness)
        NotBitPerfectReason.Crossfade -> s.get(R.string.audio_why_crossfade)
        NotBitPerfectReason.VoiceOver -> s.get(R.string.audio_why_voice_over)
        is NotBitPerfectReason.InAppVolume -> s.get(R.string.audio_why_volume, reason.level)
        NotBitPerfectReason.Muted -> s.get(R.string.audio_why_muted)
        NotBitPerfectReason.ServerUnconfirmed -> s.get(R.string.audio_why_unconfirmed)
        NotBitPerfectReason.OutputNotDetected -> s.get(R.string.audio_why_output_not_detected)
        NotBitPerfectReason.TimingAdjusted -> s.get(R.string.audio_why_timing)
        is NotBitPerfectReason.LossySource, is NotBitPerfectReason.LossyDelivery, NotBitPerfectReason.Bluetooth -> ""
    }
}

/* What Now playing's line says, taken apart. How Bluetooth encodes it is not known, so nothing is said of that. */
private fun heardFacts(path: AudioPath, s: Strings): List<Fact> =
    path.line?.format?.takeUnless { path.outcome == PathOutcome.LOSSY_BLUETOOTH }?.let { formatFacts(it, s, from = path.stage<PathStage.Source>()?.format) }.orEmpty()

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
    PathFix.MatchOutput, PathFix.HighSampleRates, PathFix.StreamFormat -> s.get(R.string.audio_fix_open_settings, s.get(R.string.settings_category_this_device))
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

/* `from` is the source's format, whose rate and depth are noted where these are others. */
private fun formatFacts(format: FormatParts, s: Strings, from: FormatParts? = null): List<Fact> {
    val note = { source: Int?, own: Int, text: (Int) -> String -> source?.takeIf { it != own }?.let { s.get(R.string.audio_note_from, text(it)) } }
    val rate = { hertz: Int -> s.get(R.string.audio_khz, kiloHertz(hertz)) }
    val depth = { bits: Int -> s.get(R.string.audio_bits, bits) }
    return listOfNotNull(
        Fact(s.get(R.string.audio_fact_format), codecText(format, s)),
        format.sampleRate?.let { Fact(s.get(R.string.audio_fact_sample_rate), rate(it), note(from?.sampleRate, it, rate)) },
        format.bitDepth?.takeUnless { format.isFloat }?.let { Fact(s.get(R.string.audio_fact_bit_depth), depth(it), note(from?.bitDepth, it, depth)) },
        format.bitRate?.let { Fact(s.get(R.string.audio_fact_bit_rate), s.get(R.string.audio_kbps, it)) },
    )
}

private fun cardOf(stage: PathStage, path: AudioPath, s: Strings): PathCard? {
    val source = path.stage<PathStage.Source>()
    val fact = { label: Int, value: String -> Fact(s.get(label), value) }
    return when (stage) {
        is PathStage.Source -> PathCard(
            s.get(R.string.audio_stage_source),
            qualityClass(stage.quality, s),
            listOfNotNull(stage.provider?.let { fact(R.string.audio_fact_from, it.name) }) +
                stage.format?.let { formatFacts(it, s) }.orEmpty() +
                listOfNotNull(
                    stage.channels?.let { fact(R.string.audio_fact_channels, channelsText(it, s)) },
                    stage.loudness?.let { fact(R.string.audio_fact_loudness, loudnessText(it, s)) },
                    stage.albumLoudness?.let { fact(R.string.audio_fact_album_loudness, loudnessText(it, s)) },
                    stage.size?.let { fact(R.string.audio_fact_size, s.get(R.string.audio_megabytes, oneDecimal(it / BYTES_PER_MEGABYTE))) },
                    stage.duration?.let { fact(R.string.audio_fact_length, formatTime(it)) },
                ),
        )
        is PathStage.Server -> PathCard(
            s.get(R.string.audio_stage_server),
            quality = null,
            stage.pcm?.let { formatFacts(it, s) }.orEmpty() +
                normalizationFacts(stage.normalization, source?.provider?.name ?: s.get(R.string.audio_place_source), s) +
                listOfNotNull(
                    crossfadeText(stage.crossfade)?.let { fact(R.string.audio_crossfade, s.get(it, source?.provider?.name ?: s.get(R.string.audio_place_source))) },
                    dsp(stage.dsp, s)?.let { fact(R.string.audio_dsp, it) },
                    stage.playbackSpeed?.takeIf { it != 1.0 }?.let { fact(R.string.audio_fact_speed, s.get(R.string.audio_speed, shortNumber(it))) },
                    fact(R.string.audio_reason_overlay, s.get(R.string.settings_on)).takeIf { stage.overlay },
                ),
        )
        is PathStage.Delivery -> PathCard(
            s.get(R.string.audio_stage_delivery),
            qualityClass(stage.quality, s),
            listOfNotNull(stage.asked?.let { fact(R.string.audio_fact_asked_for, formatText(it, s)) }) +
                stage.format?.let { formatFacts(it, s, from = source?.format?.takeIf { from -> from.lossless && it.lossless }) }.orEmpty() +
                listOfNotNull(stage.via?.let { fact(R.string.audio_fact_via, it) }),
        )
        is PathStage.Decoder -> stage.decoded?.takeUnless { it == path.stage<PathStage.Delivery>()?.format }
            ?.let { PathCard(s.get(R.string.audio_stage_decoder), quality = null, formatFacts(it, s)) }
        /* The summary has them. */
        is PathStage.Volume, is PathStage.Output, is PathStage.Speaker -> null
    }
}

private fun outputFacts(path: AudioPath, s: Strings): List<Fact> =
    path.stage<PathStage.Output>()?.output?.let { deviceFacts(it, path, s) }.orEmpty() +
        listOfNotNull(
            path.stage<PathStage.Volume>()?.let {
                Fact(s.get(R.string.audio_stage_volume), s.get(R.string.tag_volume_value, it.level), note = s.get(R.string.audio_reason_muted).takeIf { _ -> it.muted })
            },
            path.stage<PathStage.Speaker>()?.let { Fact(s.get(R.string.audio_fact_speaker), it.name) },
        )

/* Some systems name the device after its connection. Where the output does not report its depth, what it is given is said instead. */
private fun deviceFacts(output: OutputFormat, path: AudioPath, s: Strings): List<Fact> {
    val device = output.device
    val route = device?.route?.let { s.get(routeText(it)) }
    val given = path.stage<PathStage.Decoder>()?.decoded?.takeIf { output.bitDepth == null && it.bitDepth != null }
    return listOfNotNull(
        device?.name?.takeUnless { it.equals(route, ignoreCase = true) }?.let { R.string.audio_fact_device to it },
        route?.let { R.string.audio_fact_connection to it },
        given?.let { depthAndRate(it.bitDepth, it.sampleRate, s) }?.let { R.string.audio_fact_receives to it },
        depthAndRate(output.bitDepth, output.sampleRate, s)?.let { R.string.audio_fact_running_at to it },
        depthAndRate(device?.maxBitDepth, device?.maxSampleRate, s)?.let { R.string.audio_fact_supports to it },
    ).map { (label, value) -> Fact(s.get(label), value) }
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

private fun channelsText(channels: Int, s: Strings): String = when (channels) {
    1 -> s.get(R.string.audio_reason_mono)
    STEREO -> s.get(R.string.audio_channels_stereo)
    else -> channels.toString()
}

private fun oneDecimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

private fun loudnessText(lufs: Double, s: Strings): String = s.get(R.string.audio_lufs, signedDecibels(lufs))

private fun codecAndBitRate(format: FormatParts, s: Strings) = listOfNotNull(format.codec, format.bitRate?.let { s.get(R.string.audio_kbps, it) }).joinToString(" ")

private fun rates(from: Int, to: Int, s: Strings) = s.get(R.string.audio_khz, kiloHertz(from) + ARROW + kiloHertz(to))

private fun depths(from: Int, to: Int, s: Strings) = "$from$ARROW${s.get(R.string.audio_bits, to)}"

/* The server leaves normalization out both when it is off and when its mode is unknown. What the source applied has no figures. */
private fun normalizationFacts(normalization: Normalization?, sourceName: String, s: Strings): List<Fact> {
    val mode = normalization?.mode?.let(::normalisationText)?.let { s.get(it, sourceName) } ?: return emptyList()
    val by = when (normalization.measurementSource) {
        MeasurementSource.TRACK -> s.get(R.string.audio_note_by_track)
        MeasurementSource.ALBUM -> s.get(R.string.audio_note_by_album)
        MeasurementSource.LIVE, MeasurementSource.FALLBACK, MeasurementSource.UNKNOWN -> null
    }
    val applied = Fact(s.get(R.string.audio_normalisation), mode, by)
    if (normalization.mode == NormalizationMode.SOURCE) return listOf(applied.copy(note = null))
    return listOfNotNull(
        applied,
        normalization.appliedGainDb?.let { Fact(s.get(R.string.audio_filter_gain), s.get(R.string.audio_decibels, signedDecibels(it))) },
        normalization.targetLufs?.let { Fact(s.get(R.string.audio_fact_target), loudnessText(it, s)) },
    )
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
