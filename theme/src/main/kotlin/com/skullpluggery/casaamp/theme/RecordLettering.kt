/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7d1e6b389e4b89066a95dec6e2b887aba79a8320, file
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt (DiscNamePlate: spaced capitals between
 * the label and the rim, repeated all the way round with dots between them and turning with the record), licensed under
 * the GNU General Public License, version 3. Changed for CasaAmp, 2026: each name is laid along the ring as a whole instead
 * of letter by letter, so scripts whose letters join or combine keep their shape; long names are shortened; and the
 * ring is baked into an image off the main thread.
 */
package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.Character.UnicodeScript
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/* As fractions of the record's radius. The ring lies in the run-out, between the label and the last groove, where a real
   record has its own marks: the arm never comes over it. */
internal const val RING_RADIUS = (LABEL_RADIUS + RUN_OUT) / 2
internal const val LETTER_SIZE = 0.05f

/* In letter sizes. */
private const val LETTER_SPACING = 0.22f
private const val SMALLEST_GAP = 1.6f
private const val DOT_RADIUS = 0.1f
private const val RING_HALF_WIDTH = 0.8f
private const val CAPITAL_HALF_HEIGHT = 0.355f
internal const val LETTERING_OUTER = RING_RADIUS + CAPITAL_HALF_HEIGHT * LETTER_SIZE

private const val INK_ALPHA = 0.5f
private val ink = ColorFilter.tint(Color.White)

/* The names around the label. The ring is drawn once per track, in one ink (an alpha-only image, a quarter of the
   memory a coloured one takes), and only turns after that; the last ring stays until the next is ready. */
@Composable
internal fun RecordLettering(names: List<String>, modifier: Modifier = Modifier) {
    var side by remember { mutableIntStateOf(0) }
    var ring by remember { mutableStateOf<Ring?>(null) }
    LaunchedEffect(names, side) {
        ring = if (side == 0 || names.isEmpty()) null else withContext(Dispatchers.Default) { bakeRing(names, side / 2f) }
    }
    Box(modifier = modifier.onSizeChanged { side = min(it.width, it.height) }.drawBehind { ring?.let { drawRing(it) } })
}

private class Ring(val image: ImageBitmap, val recordRadius: Float, val pieces: List<IntRect>)

/* On a record of another size than the ring was drawn for, until the next one is ready, it is as large as that asks. */
private fun DrawScope.drawRing(ring: Ring) = scale(size.minDimension / 2 / ring.recordRadius) {
    val corner = IntOffset(((size.width - ring.image.width) / 2).toInt(), ((size.height - ring.image.height) / 2).toInt())
    ring.pieces.forEach { drawImage(ring.image, it.topLeft, it.size, corner + it.topLeft, it.size, alpha = INK_ALPHA, colorFilter = ink) }
}

/* A square image without its empty middle, as four pieces, so a frame does not blend pixels that hold nothing. */
internal fun ringPieces(side: Int, innerRadius: Float): List<IntRect> {
    val near = ceil(side / 2f - innerRadius / sqrt(2f)).toInt()
    val far = side - near
    return listOf(IntRect(0, 0, far, near), IntRect(far, 0, side, far), IntRect(near, far, side, side), IntRect(0, near, near, side))
}

/* How names go round a ring: how often, how wide each may be, and the gap after each. */
internal class RingFit(val repeats: Int, val widths: List<Float>, val gap: Float)

/* As many repeats as fit with at least `smallestGap` after each name, what is left spread over the gaps. When even one
   does not fit, a name longer than its share is shortened to what the other leaves. */
internal fun fitRing(widths: List<Float>, circumference: Float, smallestGap: Float): RingFit {
    val room = circumference - smallestGap * widths.size
    val fitted = widths.map { min(it, max(room / widths.size, room - (widths.sum() - it))) }
    val repeats = (circumference / (fitted.sum() + smallestGap * widths.size)).toInt().coerceAtLeast(1)
    return RingFit(repeats, fitted, (circumference / repeats - fitted.sum()) / widths.size)
}

private val spacedScripts = setOf(
    UnicodeScript.COMMON, UnicodeScript.INHERITED, UnicodeScript.LATIN, UnicodeScript.GREEK, UnicodeScript.CYRILLIC,
    UnicodeScript.HAN, UnicodeScript.HIRAGANA, UnicodeScript.KATAKANA, UnicodeScript.HANGUL,
)

/* Letters that join (Arabic) or combine (Devanagari, Thai) would come apart. */
internal fun canSpaceLetters(text: String): Boolean = text.codePoints().allMatch { UnicodeScript.of(it) in spacedScripts }

private fun bakeRing(names: List<String>, recordRadius: Float): Ring {
    val letter = LETTER_SIZE * recordRadius
    val radius = RING_RADIUS * recordRadius
    val outer = radius + RING_HALF_WIDTH * letter
    val side = ceil(outer * 2).toInt()
    val middle = side / 2f
    val image = Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8)
    val canvas = Canvas(image)
    val capitals = names.map { it.uppercase(Locale.ROOT) }
    val paints = capitals.map { name ->
        TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.DEFAULT, 600, false)
            textSize = letter
            letterSpacing = if (canSpaceLetters(name)) LETTER_SPACING else 0f
        }
    }
    val circumference = 2 * PI.toFloat() * radius
    val fit = fitRing(capitals.mapIndexed { i, name -> paints[i].measureText(name) }, circumference, SMALLEST_GAP * letter)
    val texts = capitals.mapIndexed { i, name -> TextUtils.ellipsize(name, paints[i], ceil(fit.widths[i]), TextUtils.TruncateAt.END).toString() }
    val circle = Path().apply { addArc(middle - radius, middle - radius, middle + radius, middle + radius, -90f, 359.9f) }
    val belowMiddle = letter * CAPITAL_HALF_HEIGHT
    val turn = { length: Float -> canvas.rotate(360f * length / circumference, middle, middle) }
    repeat(fit.repeats) {
        texts.forEachIndexed { i, text ->
            canvas.drawTextOnPath(text, circle, 0f, belowMiddle, paints[i])
            turn(fit.widths[i] + fit.gap / 2)
            canvas.drawCircle(middle, middle - radius, DOT_RADIUS * letter, paints[i])
            turn(fit.gap / 2)
        }
    }
    image.prepareToDraw()
    return Ring(image.asImageBitmap(), recordRadius, ringPieces(side, radius - RING_HALF_WIDTH * letter))
}
