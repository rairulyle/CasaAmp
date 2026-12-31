package com.skullpluggery.casaamp.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.skullpluggery.casaamp.core.audio.QualityTier

internal class QualityBadgeColors(val goldFill: Color, val goldEdge: Color, val goldText: Color, val silverEdge: Color, val silverText: Color)

private val goldAndSilver = QualityBadgeColors(
    goldFill = Color(0xFFE2B444),
    goldEdge = Color(0xFF8C6A1C),
    goldText = Color(0xFF2B1E00),
    silverEdge = Color(0xFFC3C9D2),
    silverText = Color(0xFFE4E8EE),
)

/* Further apart in brightness than gold and silver are: in a list the two differ by nothing else. */
private val whiteAndGray = QualityBadgeColors(
    goldFill = Color(0xFFFFFFFF),
    goldEdge = Color(0xFF757575),
    goldText = Color(0xFF000000),
    silverEdge = Color(0xFF9E9E9E),
    silverText = Color(0xFFE8E8E8),
)

/* The same over any artwork: QualityBadgeTest checks them against every theme's fills. */
internal val CasaColors.badges: QualityBadgeColors get() = if (pureBlack) whiteAndGray else goldAndSilver

val QualityBadgeHeight = 24.dp
private val badgeTextMargin = 2.dp
private val badgeShape = RoundedCornerShape(6.dp)
private val glyphSize = 12.dp
private val edgeWidth = 1.5.dp
private val badgeText = CasaType.badge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
private val barHeights = listOf(0.45f, 1f, 0.7f, 0.3f)

/* Grows with a large font, so the word on the badge is never cut. */
@Composable
fun qualityBadgeHeight(): Dp = with(LocalDensity.current) { badgeText.lineHeight.toDp() + badgeTextMargin * 2 }.coerceAtLeast(QualityBadgeHeight)

/* CasaAmp's own mark for a stream's tier, drawn in code: gold for hi-res, silver for lossless. `label` is the
   word on it, from the app's strings. */
@Composable
fun QualityBadge(tier: QualityTier, label: String, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors.badges
    val gold = tier == QualityTier.HI_RES
    val ink = if (gold) colors.goldText else colors.silverText
    Row(
        modifier = modifier
            .height(qualityBadgeHeight())
            .then(if (gold) Modifier.background(colors.goldFill, badgeShape) else Modifier)
            .border(edgeWidth, if (gold) colors.goldEdge else colors.silverEdge, badgeShape)
            .padding(horizontal = CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.small / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Waveform(ink)
        BasicText(text = label, style = badgeText.copy(color = ink), maxLines = 1)
    }
}

/* The badge without its word, for where there is no room for one: `label` is what a screen reader says. */
@Composable
fun QualityIcon(tier: QualityTier, label: String, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors.badges
    val gold = tier == QualityTier.HI_RES
    Box(
        modifier = modifier
            .size(qualityBadgeHeight())
            .then(if (gold) Modifier.background(colors.goldFill, badgeShape) else Modifier)
            .border(edgeWidth, if (gold) colors.goldEdge else colors.silverEdge, badgeShape)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Waveform(if (gold) colors.goldText else colors.silverText)
    }
}

/* How high Roboto's capitals are, as a part of the font's size. */
private const val CAP_HEIGHT = 0.711f

/* As high as the capitals of the text it follows, however large the font is. */
internal fun inlineBadgeHeight(fontSize: Dp): Dp = fontSize * CAP_HEIGHT

/* The badge at the end of a line of `text`: as high as its letters. At that size an edge would only make it heavy, so the
   silver one is filled as well. */
@Composable
fun InlineQualityBadge(tier: QualityTier, label: String, text: TextStyle, modifier: Modifier = Modifier) {
    val colors = CasaTheme.colors.badges
    val height = inlineBadgeHeight(with(LocalDensity.current) { text.fontSize.toDp() })
    Box(
        modifier = modifier
            .size(height * INLINE_ASPECT, height)
            .background(if (tier == QualityTier.HI_RES) colors.goldFill else colors.silverEdge, RoundedCornerShape(height * INLINE_CORNER))
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Waveform(colors.goldText, height * INLINE_GLYPH)
    }
}

private const val INLINE_ASPECT = 1.3f
private const val INLINE_CORNER = 0.25f
private const val INLINE_GLYPH = 0.7f

@Composable
private fun Waveform(color: Color, height: Dp = glyphSize) {
    Canvas(modifier = Modifier.size(height)) {
        val gap = size.width / (barHeights.size * 2 - 1)
        barHeights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction
            drawRoundRect(
                color = color,
                topLeft = Offset(index * 2 * gap, (size.height - barHeight) / 2),
                size = Size(gap, barHeight),
                cornerRadius = CornerRadius(gap / 2),
            )
        }
    }
}

@Preview
@Composable
private fun QualityBadgePreview() {
    Row(modifier = Modifier.background(Color(0xFF17171D)).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        QualityBadge(QualityTier.HI_RES, "HI-RES")
        QualityBadge(QualityTier.LOSSLESS, "LOSSLESS")
        QualityIcon(QualityTier.HI_RES, "HI-RES")
        QualityIcon(QualityTier.LOSSLESS, "LOSSLESS")
    }
}
