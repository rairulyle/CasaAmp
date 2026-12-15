package com.skullpluggery.casaamp.ui.tv.nowplaying

import com.skullpluggery.casaamp.ui.common.effects.ArtworkStatus
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextShadeTest {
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
            assertTrue(contrast(luminance, shade, textAlpha = 0.7) >= 4.5, "subtitle over $luminance with $shade")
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
        assertTrue(contrast(1f, white - 0.02f, textAlpha = 0.7) < 4.5)
    }

    @Test
    fun noArtworkHasNoShade() = assertEquals(0f, textShadeOf(ArtworkStatus.None))

    @Test
    fun aTrackWhoseArtworkIsNotReadYetIsShadedAsIfItWereWhite() {
        assertEquals(textShadeFor(1f), textShadeOf(ArtworkStatus.Loading(previous = null)))
    }
}
