package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeHeroArtTest {
    private val seeds = listOf(0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF43A047, 0xFF8E24AA, 0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }
    private val palettes = seeds.map { "seed $it" to themeColors(Themes.dynamic, artworkPalette(it)) } + ("black" to oledBlackColors)
    private val heights = List(101) { it / 100f }

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /* What lies behind the text at `y` over white artwork, on a page that has not been scrolled. */
    private fun behind(y: Float, textTop: Float, backdrop: Color, barHasBacking: Boolean = false, x: Float = 0f, textEnd: Float? = null): Color {
        val picture = mix(Color.White, Color.Black, HOME_HERO_DIM)
        val shaded = Color.Black.copy(alpha = if (textEnd == null) textShadeAt(y, textTop) else besideShadeDown(y, textTop) * besideShadeAcross(x, textEnd)).compositeOver(Color.Black.copy(alpha = topShadeAt(y, barHasBacking)).compositeOver(picture))
        return backdrop.copy(alpha = backdropAt(y, textTop)).compositeOver(shaded)
    }

    @Test fun theTextReadsOverWhiteArtworkInEveryPalette() {
        palettes.forEach { (name, colors) ->
            for (textTop in listOf(0.4f, 0.55f, 0.7f)) for (backed in listOf(false, true)) {
                heights.filter { it >= textTop }.forEach { y ->
                    listOf(colors.tonalTop, colors.background).forEach { backdrop ->
                        assertTrue(contrast(colors.textSecondary, behind(y, textTop, backdrop, backed)) >= 4.5f, "$name: text at $y of a block from $textTop")
                    }
                }
            }
        }
    }

    private val textsBeside = listOf(0.4f, 0.55f, 0.7f).flatMap { top -> listOf(0.2f, 0.35f, 0.56f).map { top to it } }

    @Test fun theTextReadsOverWhiteArtworkUpToItsEndWhereArtworkIsLeftBesideIt() {
        palettes.forEach { (name, colors) ->
            textsBeside.forEach { (textTop, textEnd) ->
                heights.filter { it >= textTop }.forEach { y ->
                    listOf(colors.tonalTop, colors.background).forEach { backdrop ->
                        val ground = behind(y, textTop, backdrop, barHasBacking = true, x = textEnd, textEnd = textEnd)
                        assertTrue(contrast(colors.textSecondary, ground) >= 4.5f, "$name: text at $y of a block from $textTop to $textEnd")
                    }
                }
            }
        }
    }

    @Test fun theShadeBesideTheTextHasNoEdgeAndLeavesTheArtworkBright() {
        textsBeside.forEach { (textTop, textEnd) ->
            val across = heights.map { TEXT_SHADE * besideShadeAcross(it, textEnd) }
            val down = heights.map { besideShadeDown(it, textTop) }
            listOf(across, down).forEach { shade -> assertTrue(shade.zipWithNext { a, b -> abs(b - a) }.max() < 0.021f, "beside $textEnd, over $textTop") }
            assertTrue(across.last() < 0.01f, "the picture is itself at the far edge beside $textEnd: ${across.last()}")
        }
    }

    @Test fun theStatusBarAndTheTitleReadOverWhiteArtwork() {
        heights.filter { it <= 0.2f }.forEach { y ->
            assertTrue(contrast(Color.White, behind(y, textTop = 0.6f, backdrop = Color.Black)) >= 4.5f, "at $y")
        }
        heights.filter { it <= 0.12f }.forEach { y ->
            assertTrue(contrast(Color.White, behind(y, textTop = 0.45f, backdrop = Color.Black, barHasBacking = true)) >= 4.5f, "with a backed bar, at $y")
        }
    }

    @Test fun theArtworkIsGoneAtTheBottomWithoutALine() {
        assertEquals(1f, backdropAt(1f, 0.6f))
        assertEquals(0f, backdropAt(0.6f, 0.6f))
        val steps = List(1001) { backdropAt(it / 1000f, 0.6f) }.zipWithNext { a, b -> b - a }
        assertTrue(steps.all { it >= 0f })
        assertTrue(steps.zipWithNext { a, b -> abs(b - a) }.max() < 0.0005f, "its slope never changes at once")
    }

    @Test fun thePictureComesInFromTheRightAndEndsWhole() {
        assertEquals(1f, wipeEdge(0f).start)
        assertTrue(wipeEdge(1f).endInclusive <= 1e-6f)
        assertTrue(List(11) { wipeEdge(it / 10f).start }.zipWithNext().all { (before, after) -> after < before })
    }

    @Test fun aPictureThatDriftsAlwaysFillsTheHero() = List(41) { it / 20f - 1f }.forEach { offset ->
        val (scale, shift) = driftAt(offset)
        assertTrue(0.5f - scale / 2 + shift <= 1e-6f && 0.5f + scale / 2 + shift >= 1f - 1e-6f, "at $offset")
        assertTrue(abs(shift) <= abs(offset) * CasaMotion.WORDS_TRAVEL, "the words go further than the picture")
        if (offset == 0f) assertEquals(Drift(1f, 0f), driftAt(offset))
    }

    @Test fun aPageIsAtRestOrOnItsWayToTheNext() {
        assertEquals(Turn(2, 0f), turnAt(2f))
        assertEquals(Turn(2, 0f), turnAt(1.9999f))
        assertEquals(Turn(2, 0f), turnAt(2.0001f))
        assertEquals(Turn(1, 0.75f), turnAt(1.75f))
        assertEquals(Turn(0, 0.25f), turnAt(0.25f))
    }

    @Test fun aPictureWithoutANeighbourFadesWithItsPage() {
        assertEquals(1f, presenceOf(from = true, to = true, part = 0.5f))
        assertEquals(0.75f, presenceOf(from = true, to = false, part = 0.25f))
        assertEquals(0.25f, presenceOf(from = false, to = true, part = 0.25f))
        assertEquals(0f, presenceOf(from = false, to = false, part = 0.25f))
    }

    private fun lines(side: Int) = Pixels(IntArray(side * side) { if (it / side / 4 % 2 == 0) -1 else 0xFF shl 24 }, side, side)

    private fun rowRange(image: Pixels, rows: IntRange) = rows.map { image.argb[it * image.width + image.width / 2] and 0xFF }.let { it.max() - it.min() }

    @Test fun thePictureIsSharpInTheMiddleAndSoftAtTheTopAndTheBottom() {
        val baked = bakeHomeHero(lines(256))
        assertTrue(rowRange(baked, 118..128) > 150, "middle")
        assertTrue(rowRange(baked, 0..10) < 40, "top")
        assertTrue(rowRange(baked, 246..255) < 40, "bottom")
    }

    @Test fun whiteArtworkIsDimmedAndNothingLetsThePageThrough() {
        val white = bakeHomeHero(Pixels(IntArray(100 * 80) { -1 }, 100, 80))
        assertTrue(white.argb.all { it and 0xFF in 162..164 && it ushr 24 == 0xFF })
        val clear = bakeHomeHero(Pixels(IntArray(100 * 80), 100, 80))
        assertTrue(clear.argb.all { it == 0xFF shl 24 })
    }

    private fun dimmed(shade: Int) = (shade * (1 - HOME_HERO_DIM) + 0.5f).toInt()

    @Test fun aPictureLandsAsSoftAsTheHeroThatTakesItsPlace() {
        val side = 256
        val picture = Pixels(IntArray(side * side) { i -> if (i / side / 40 % 2 == 0) -1 else 0xFF shl 24 }, side, side)
        val baked = bakeHomeHero(picture)
        val soft = softWhole(picture, aspect = 1f)
        listOf(0.01f, 0.05f, 0.1f, 0.9f, 0.97f).forEach { y ->
            val row = (y * side).toInt()
            val sharpShade = picture.argb[row * side] and 0xFF
            val softShade = soft.argb[(y * soft.height).toInt() * soft.width] and 0xFF
            val lands = dimmed((sharpShade + (softShade - sharpShade) * softnessAt(y)).toInt())
            assertEquals(baked.argb[row * side] and 0xFF, lands, "at $y", 14)
        }
    }

    private fun assertEquals(expected: Int, actual: Int, message: String, within: Int) = assertTrue(kotlin.math.abs(expected - actual) <= within, "$message: $expected, $actual")

    @Test fun anArtistsPictureIsWholeAtItsTopAndHomesIsShadedAndSoftThere() {
        val upper = heights.filter { it < 0.5f }
        listOf(false, true).forEach { backed ->
            assertTrue(heights.all { topShadeAt(it, backed, shadedTop = false) == 0f })
            assertEquals(if (backed) 0.7f else 0.86f, topShadeAt(0f, backed))
        }
        assertTrue(upper.all { softnessAt(it, shadedTop = false) == 0f })
        assertEquals(1f, softnessAt(0f))
        heights.filter { it >= 0.5f }.forEach { assertEquals(softnessAt(it), softnessAt(it, shadedTop = false)) }
        val lines = lines(256)
        val whole = bakeHomeHero(lines, shadedTop = false)
        assertTrue((0 until 128 * 256).all { whole.argb[it] and 0xFF == dimmed(lines.argb[it] and 0xFF) })
        assertTrue(rowRange(bakeHomeHero(lines), 0..15) < rowRange(whole, 0..15))
    }
}
