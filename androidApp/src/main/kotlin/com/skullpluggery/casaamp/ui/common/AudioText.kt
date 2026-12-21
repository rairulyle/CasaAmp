package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.DeductionReason
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspFilterType
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.providers.ProviderNames
import java.util.Locale
import kotlin.math.abs

private const val SEPARATOR = " · "
private const val HZ_PER_KHZ = 1000.0
private const val MINUS = '\u2212'

fun interface Strings {
    fun get(@StringRes id: Int, vararg args: Any): String
}

@Composable
fun rememberStrings(): Strings {
    val resources = LocalResources.current
    return remember(resources) { Strings { id, args -> if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args) } }
}

internal fun kiloHertz(sampleRate: Int): String {
    val khz = sampleRate / HZ_PER_KHZ
    return if (khz % 1.0 == 0.0) khz.toInt().toString() else String.format(Locale.ROOT, "%.1f", khz).trimEnd('0').trimEnd('.')
}

internal fun signedDecibels(db: Double): String {
    val text = String.format(Locale.ROOT, "%.1f", abs(db))
    return when {
        db < 0 -> "$MINUS$text"
        db > 0 -> "+$text"
        else -> text
    }
}

internal fun points(points: Int) = "$MINUS$points"

fun formatText(parts: FormatParts, s: Strings, codec: Boolean = true): String = listOfNotNull(
    parts.codec.takeIf { codec },
    parts.bitDepth?.let { s.get(if (parts.isFloat) R.string.audio_bits_float else R.string.audio_bits, it) },
    parts.sampleRate?.let { s.get(R.string.audio_khz, kiloHertz(it)) },
    parts.bitRate?.let { s.get(R.string.audio_kbps, it) },
).joinToString(SEPARATOR)

/* SHORT leaves out the codec, as the badge already says what kind of format it is; NONE leaves the format out. */
enum class FormatLevel { FULL, SHORT, NONE }

data class QualityForm(val format: FormatLevel, val withSource: Boolean)

/*
 * A quality mark's forms, fullest first, for where it has little room. The format shortens and goes first, then the
 * source name; the badge stays longest, and so does a lossy stream's bit rate, which stands in for a badge.
 */
fun qualityForms(line: QualityLine, from: FormatLevel): List<QualityForm> {
    val levels = FormatLevel.entries.filter { it >= from && (it != FormatLevel.NONE || line.tier != null) }
    if (line.sourceName == null) return levels.map { QualityForm(it, withSource = false) }
    return levels.map { QualityForm(it, withSource = true) } + QualityForm(levels.last(), withSource = false)
}

fun qualityFormText(line: QualityLine, form: QualityForm, s: Strings): String {
    val format = when (form.format) {
        FormatLevel.FULL -> formatText(line.format, s, codec = true)
        FormatLevel.SHORT -> formatText(line.format, s, codec = false)
        FormatLevel.NONE -> ""
    }
    return listOfNotNull(format.ifEmpty { null }, line.sourceName?.takeIf { form.withSource }).joinToString(SEPARATOR)
}

fun qualityLineText(line: QualityLine, s: Strings, short: Boolean = false): String =
    qualityFormText(line, QualityForm(if (short) FormatLevel.SHORT else FormatLevel.FULL, withSource = true), s)

/*
 * The fullest form that fits beside the text without covering it; else the shortest that still names the source, as
 * long as it fits the whole room; else the shortest that fits at all.
 */
fun chooseForm(widths: List<Int>, withSource: List<Boolean>, free: Int, room: Int): Int? =
    widths.indexOfFirst { it <= free }.takeIf { it >= 0 }
        ?: widths.indices.lastOrNull { withSource[it] && widths[it] <= room }
        ?: widths.indices.lastOrNull { widths[it] <= room }

/* What the focused album or track carries, at its source; the other kinds have no format of their own. */
fun heroQualityOf(item: MediaItem, providers: ProviderNames): QualityLine? =
    if (item.mediaType == MediaType.ALBUM || item.mediaType == MediaType.TRACK) listedQualityOf(item, providers) else null

@StringRes
fun tierLabel(tier: QualityTier): Int = when (tier) {
    QualityTier.HI_RES -> R.string.badge_hi_res
    QualityTier.LOSSLESS -> R.string.badge_lossless
}

@StringRes
fun ratingWords(quality: AudioQuality): Int = when (quality) {
    AudioQuality.HI_RES -> R.string.audio_rating_hi_res
    AudioQuality.LOSSLESS -> R.string.audio_rating_lossless
    AudioQuality.STANDARD -> R.string.audio_rating_standard
    AudioQuality.LOW -> R.string.audio_rating_low
    AudioQuality.UNKNOWN -> R.string.audio_rating_unknown
}

@StringRes
fun deductionText(reason: DeductionReason): Int = when (reason) {
    DeductionReason.LOSSY_SOURCE_LOW -> R.string.audio_deduction_lossy_source_low
    DeductionReason.LOSSY_SOURCE -> R.string.audio_deduction_lossy_source
    DeductionReason.LOSSY_DELIVERY -> R.string.audio_deduction_lossy_delivery
    DeductionReason.RESAMPLED -> R.string.audio_deduction_resampled
    DeductionReason.REDUCED_DEPTH -> R.string.audio_deduction_reduced_depth
    DeductionReason.DSP -> R.string.audio_deduction_dsp
    DeductionReason.PLAYBACK_SPEED -> R.string.audio_deduction_speed
    DeductionReason.NORMALISATION -> R.string.audio_deduction_normalisation
    DeductionReason.CROSSFADE -> R.string.audio_deduction_crossfade
    DeductionReason.IN_APP_VOLUME -> R.string.audio_deduction_volume
    DeductionReason.OUTPUT_RESAMPLED -> R.string.audio_deduction_output_resampled
    DeductionReason.OUTPUT_REDUCED_DEPTH -> R.string.audio_deduction_output_reduced_depth
}

@StringRes
fun normalisationText(mode: NormalizationMode): Int? = when (mode) {
    NormalizationMode.DISABLED -> R.string.audio_off
    NormalizationMode.DYNAMIC, NormalizationMode.FALLBACK_DYNAMIC -> R.string.audio_normalisation_dynamic
    NormalizationMode.MEASUREMENT_ONLY -> R.string.audio_normalisation_measured
    NormalizationMode.FIXED_GAIN, NormalizationMode.FALLBACK_FIXED_GAIN -> R.string.audio_normalisation_fixed
    NormalizationMode.SOURCE -> R.string.audio_normalisation_source
    NormalizationMode.UNKNOWN -> null
}

@StringRes
fun crossfadeText(mode: CrossfadeMode): Int? = when (mode) {
    CrossfadeMode.DISABLED -> R.string.audio_off
    CrossfadeMode.SMART_CROSSFADE -> R.string.audio_crossfade_smart
    CrossfadeMode.STANDARD_CROSSFADE -> R.string.audio_crossfade_standard
    CrossfadeMode.SOURCE -> R.string.audio_crossfade_source
    CrossfadeMode.UNKNOWN -> null
}

@StringRes
fun dspStateText(state: DspState): Int? = when (state) {
    DspState.ENABLED -> R.string.audio_on
    DspState.DISABLED -> R.string.audio_off
    DspState.DISABLED_BY_UNSUPPORTED_GROUP -> R.string.audio_dsp_off_in_group
    DspState.UNKNOWN -> null
}

@StringRes
fun filterText(type: DspFilterType): Int = when (type) {
    DspFilterType.PARAMETRIC_EQ -> R.string.audio_filter_parametric_eq
    DspFilterType.TONE_CONTROL -> R.string.audio_filter_tone_control
    DspFilterType.GAIN -> R.string.audio_filter_gain
    DspFilterType.BALANCE -> R.string.audio_filter_balance
    DspFilterType.CONVOLUTION -> R.string.audio_filter_convolution
    DspFilterType.HIGH_LOW_PASS -> R.string.audio_filter_high_low_pass
    DspFilterType.STEREO_WIDTH -> R.string.audio_filter_stereo_width
    DspFilterType.CROSSFEED -> R.string.audio_filter_crossfeed
    DspFilterType.TRANSPOSE -> R.string.audio_filter_transpose
    DspFilterType.SAFETY_LIMITER -> R.string.audio_filter_safety_limiter
    DspFilterType.COMPRESSOR -> R.string.audio_filter_compressor
    DspFilterType.UNKNOWN -> R.string.audio_filter_unknown
}
