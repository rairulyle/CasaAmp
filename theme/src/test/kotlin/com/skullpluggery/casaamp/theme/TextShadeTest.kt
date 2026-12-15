package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextShadeTest {
    private val colors = Themes.glass.let { casaColors((it.palette as ThemePalette.Fixed).colors, it.surface) }
    private val subtitleAlpha = colors.textSecondary.alpha.toDouble()

    private fun textShadeFor(luminance: Float) = textShadeFor(luminance, colors.textSecondary, colors.shade)

    private fun linear(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    private fun encoded(luminance: Double) =
        if (luminance <= 0.0031308) luminance * 12.92 else 1.055 * luminance.pow(1 / 2.4) - 0.055

    /* Contrast of white text drawn at `textAlpha` over a grey of `background` luminance under a black shade. */
    private fun contrast(background: Float, shade: Float, textAlpha: Double): Double {
        val behind = encoded(background.toDouble()) * (1 - shade)
        val text = textAlpha + (1 - textAlpha) * behind
        return (linear(text) + 0.05) / (linear(behind) + 0.05)
    }

    @Test
    fun titleAndSubtitleReachFourAndAHalfToOneOverAnyArtwork() {
        listOf(0f, 0.02f, 0.05f, 0.2f, 0.5f, 0.8f, 1f).forEach { luminance ->
            val shade = textShadeFor(luminance)
            assertTrue(contrast(luminance, shade, textAlpha = 1.0) >= 4.5, "title over $luminance with $shade")
            assertTrue(contrast(luminance, shade, textAlpha = subtitleAlpha) >= 4.5, "subtitle over $luminance with $shade")
        }
    }

    @Test
    fun darkArtworkGetsNoShade() {
        assertEquals(0f, textShadeFor(0f))
        assertEquals(0f, textShadeFor(0.02f))
    }

    @Test
    fun brighterArtworkGetsMoreShadeButNeverMoreThanItNeeds() {
        val shades = (0..20).map { textShadeFor(it / 20f) }
        assertEquals(shades.sorted(), shades)
        val white = textShadeFor(1f)
        assertTrue(contrast(1f, white - 0.02f, textAlpha = subtitleAlpha) < 4.5)
    }

    @Test
    fun noArtworkHasNoShade() = assertEquals(0f, textShadeOf(ArtworkStatus.None, colors.textSecondary, colors.shade))

    @Test
    fun aTrackWhoseArtworkIsNotReadYetIsShadedAsIfItWereWhite() {
        assertEquals(textShadeFor(1f), textShadeOf(ArtworkStatus.Loading(previous = null), colors.textSecondary, colors.shade))
    }

    /* The shade has the backdrop's own colour at each height, so no band shows where it fades out. */
    @Test
    fun overATonalBackdropTheShadeMatchesTheBackdropUnderTheText() {
        assertEquals(colors.shade, textShadeColor(BackdropStyle.ARTWORK, colors))
        val tonal = casaColors(artworkPalette(0xFF00897B.toInt()), SurfaceStyle.TONAL)
        val underTheText = tonalTones(tonal).at(TEXT_TOP)
        assertEquals(underTheText, textShadeColor(BackdropStyle.TONAL, tonal))
        assertTrue(underTheText != tonal.background)
        assertEquals(tonal.tonalTop, tonalTones(tonal).at(0f))
        assertEquals(tonal.background, tonalTones(tonal).at(1f))
        assertTrue(textShadeFor(1f, tonal.textSecondary, underTheText) < 1f)
    }

    private object FakeBitmap : ImageBitmap {
        override val width = 1
        override val height = 1
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    @Test
    fun theLeftAndTheCentredTitleReadTheirOwnPartOfTheCover() {
        val look = ArtworkLook(FakeBitmap, textLuminance = 0f, centredTextLuminance = 1f, lyricsLuminance = 0f, palette = artworkPalette(0xFF336699.toInt()))
        val loaded = ArtworkStatus.Loaded(look)
        assertEquals(0f, textShadeOf(loaded, colors.textSecondary, colors.shade))
        assertEquals(textShadeFor(1f), textShadeOf(loaded, colors.textSecondary, colors.shade, centred = true))
    }
}
