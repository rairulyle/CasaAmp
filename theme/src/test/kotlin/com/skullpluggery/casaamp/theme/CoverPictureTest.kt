package com.skullpluggery.casaamp.theme

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.runBlocking
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoverPictureTest {
    private val colors = casaColors(fixedPalette)
    private val covers = Crossfade<CoverPicture>(fadeOut = true)

    private fun picture(url: String?, luminance: Float, shape: FadeShape = FadeShape.SIDE) = CoverPicture(url, shape, image = null, luminance)

    private fun shade() = textShadeFor(covers.brightness(), colors.textSecondary, colors.shade)

    private fun strengths() = buildList { covers.forEachShown { cover, strength -> add(cover.url to strength) } }

    @Test
    fun aCoverAtRestIsShadedForItsOwnBrightness() = listOf(0f, 0.18f, 0.6f, 1f).forEach { luminance ->
        covers.begin(picture("$luminance", luminance), crossfade = false)
        assertEquals(luminance, covers.brightness(), 1e-4f)
    }

    /* Before, the shade followed the wanted track alone, and a bright cover that still showed stood without one. */
    @Test
    fun aBrightCoverKeepsItsShadeWhileADarkOneTakesItsPlace() {
        covers.begin(picture("white", 1f), crossfade = false)
        val whole = shade()
        covers.begin(picture("black", 0f), crossfade = true)
        assertEquals(whole, shade(), 1e-4f)
    }

    @Test
    fun aSkippedCoverIsShadedOnlyAsFarAsItShows() {
        covers.begin(picture("black", 0f), crossfade = false)
        covers.begin(picture("white", 1f), crossfade = true)
        assertEquals(0f, covers.brightness())
        covers.begin(picture("dark", 0.01f), crossfade = true)
        assertEquals(1f, strengths().first { it.first == "black" }.second)
        assertTrue(shade() < 0.01f)
    }

    /* With lyrics or without, the cover of the track before goes on at its own place, with its own fade. */
    @Test
    fun theCoverStaysWhereItIsWhenTheNextOneStandsElsewhere() {
        covers.begin(picture("a", 0.5f, FadeShape.CENTRED), crossfade = false)
        covers.begin(picture("b", 0.5f, FadeShape.SIDE), crossfade = true)
        assertEquals(listOf<Pair<String?, Float>>("a" to 1f, "b" to 0f), strengths())
        assertEquals(FadeShape.CENTRED, covers.below?.shape)
    }

    @Test
    fun aBrightnessReadLaterReplacesTheOneAssumed() = runBlocking {
        val cover = picture("a", brightestUnderText(ArtworkStatus.Loading(previous = null), centred = false))
        assertEquals(1f, cover.luminance)
        cover.lightTo(0.2f, motion = false)
        assertEquals(0.2f, cover.luminance)
    }

    @Test
    fun aCenteredCoverIsASquareInTheMiddleAndTheOtherFillsTheLeft() {
        val screen = IntSize(1920, 1080)
        assertEquals(IntRect(420, 0, 1500, 1080), coverBounds(FadeShape.CENTRED, screen))
        val side = coverBounds(FadeShape.SIDE, screen)
        assertEquals(0 to 1080, side.left to side.height)
        assertTrue(abs(side.width - 998) <= 1)
    }
}
