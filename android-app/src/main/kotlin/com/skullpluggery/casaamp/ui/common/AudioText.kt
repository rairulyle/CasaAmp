package com.skullpluggery.casaamp.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.FormatParts
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DETAIL_SEPARATOR
import com.skullpluggery.casaamp.core.model.DspFilterType
import com.skullpluggery.casaamp.core.model.NormalizationMode
import java.util.Locale
import kotlin.math.abs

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
    val text = shortNumber(abs(db))
    return when {
        db < 0 -> "$MINUS$text"
        db > 0 -> "+$text"
        else -> text
    }
}

fun formatText(parts: FormatParts, s: Strings, codec: Boolean = true): String = listOfNotNull(
    codecText(parts, s).takeIf { codec },
    parts.sampleRate?.let { s.get(R.string.audio_khz, kiloHertz(it)) },
    parts.bitDepth?.takeUnless { parts.isFloat }?.let { s.get(R.string.audio_bits, it) },
    parts.bitRate?.let { s.get(R.string.audio_kbps, it) },
).joinToString(DETAIL_SEPARATOR)

internal fun codecText(parts: FormatParts, s: Strings): String =
    parts.bitDepth?.takeIf { parts.isFloat }?.let { s.get(R.string.audio_float_pcm, it) } ?: parts.codec

/* SHORT leaves out the codec, as the badge already says what kind of format it is; NONE leaves the format out. */
enum class FormatLevel { FULL, SHORT, NONE }

/*
 * A quality mark's format, fullest first, for where it has little room: the format shortens and goes first. The
 * badge and the source's icon, both of a small fixed width, always stay, and so does a lossy stream's bit rate,
 * which stands in for a badge.
 */
fun qualityForms(line: QualityLine, from: FormatLevel): List<FormatLevel> =
    FormatLevel.entries.filter { it >= from && (it != FormatLevel.NONE || line.tier != null) }

fun qualityFormText(line: QualityLine, form: FormatLevel, s: Strings): String = when (form) {
    FormatLevel.FULL -> formatText(line.format, s, codec = true)
    FormatLevel.SHORT -> formatText(line.format, s, codec = false)
    FormatLevel.NONE -> ""
}

/* A mark's form: how much of the format, and whether the badge still has its word or is the tier's glyph alone. */
data class MarkForm(val format: FormatLevel, val badgeWord: Boolean = true)

/* The mark's forms where it stands alone, fullest first: the codec goes, then the badge's word, and only then the rate and
   the depth, for which the word comes back where it fits. Without its format, after words, it is as small as it can be. */
fun markForms(line: QualityLine, from: FormatLevel): List<MarkForm> {
    if (from == FormatLevel.NONE) return listOf(MarkForm(FormatLevel.NONE, badgeWord = false))
    val worded = qualityForms(line, from).map { MarkForm(it) }
    if (line.tier == null) return worded
    return worded.dropLast(1) + MarkForm(FormatLevel.SHORT, badgeWord = false) + worded.last() + MarkForm(FormatLevel.NONE, badgeWord = false)
}

/* The fullest form that fits beside the text without covering it; else the shortest, as long as it fits the whole room. */
fun chooseForm(widths: List<Int>, free: Int, room: Int): Int? =
    widths.indexOfFirst { it <= free }.takeIf { it >= 0 }
        ?: widths.indices.lastOrNull()?.takeIf { widths[it] <= room }

@StringRes
fun tierLabel(tier: QualityTier): Int = when (tier) {
    QualityTier.HI_RES -> R.string.badge_hi_res
    QualityTier.LOSSLESS -> R.string.badge_lossless
}

/* Null, here and for the crossfade, where a stage has nothing to add: off, unknown, or a voice-over, which the changes name.
   What the source applied takes its name. */
@StringRes
fun normalisationText(mode: NormalizationMode): Int? = when (mode) {
    NormalizationMode.DYNAMIC, NormalizationMode.FALLBACK_DYNAMIC -> R.string.audio_normalisation_dynamic
    NormalizationMode.MEASUREMENT_ONLY -> R.string.audio_normalisation_measured
    NormalizationMode.FIXED_GAIN, NormalizationMode.FALLBACK_FIXED_GAIN -> R.string.audio_normalisation_fixed
    NormalizationMode.SOURCE -> R.string.audio_applied_by
    NormalizationMode.DISABLED, NormalizationMode.UNKNOWN -> null
}

@StringRes
fun crossfadeText(mode: CrossfadeMode): Int? = when (mode) {
    CrossfadeMode.SMART_CROSSFADE -> R.string.audio_crossfade_smart
    CrossfadeMode.STANDARD_CROSSFADE -> R.string.audio_crossfade_standard
    CrossfadeMode.SOURCE -> R.string.audio_applied_by
    CrossfadeMode.DISABLED, CrossfadeMode.VOICE_OVER, CrossfadeMode.UNKNOWN -> null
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
