package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.materialkolor.hct.Hct
import com.skullpluggery.casaamp.core.theme.BackdropStyle
import com.skullpluggery.casaamp.core.theme.SurfaceStyle
import com.skullpluggery.casaamp.core.theme.ThemePalette
import com.skullpluggery.casaamp.core.theme.Themes
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricContrastTest {
    private val glass = Themes.glass.let { casaColors((it.palette as ThemePalette.Fixed).colors, it.surface) }

    private object FakeBitmap : ImageBitmap {
        override val width = 1
        override val height = 1
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    private fun loaded(lyricsLuminance: Float) = ArtworkStatus.Loaded(
        ArtworkLook(FakeBitmap, textLuminance = 0.5f, centredTextLuminance = 0.5f, lyricsLuminance = lyricsLuminance, palette = artworkPalette(0xFF336699.toInt())),
    )

    private fun contrast(text: Color, behind: Color): Double {
        val drawn = text.compositeOver(behind).luminance()
        val back = behind.luminance()
        return (max(drawn, back) + 0.05) / (min(drawn, back) + 0.05)
    }

    @Test
    fun overDarkArtworkNearLinesKeepTheDesignsFiftyFivePercent() {
        val behind = behindLyrics(glass, BackdropStyle.ARTWORK, loaded(0f))
        assertEquals(0.55f, nearAlpha(glass.text, behind))
    }

    @Test
    fun currentAndNearLinesReadAtFourAndAHalfOverAnyArtwork() {
        listOf(0f, 0.1f, 0.3f, 0.6f, 1f).forEach { luminance ->
            val behind = behindLyrics(glass, BackdropStyle.ARTWORK, loaded(luminance))
            val near = nearAlpha(glass.text, behind)
            assertTrue(contrast(glass.text, behind) >= 4.5, "current over $luminance")
            assertTrue(contrast(glass.text.copy(alpha = near), behind) >= 4.5, "near at $near over $luminance")
        }
    }

    @Test
    fun nearLinesAreNoBrighterThanTheyNeedToBe() {
        val behind = behindLyrics(glass, BackdropStyle.ARTWORK, loaded(1f))
        val near = nearAlpha(glass.text, behind)
        assertTrue(near > 0.55f)
        assertTrue(contrast(glass.text.copy(alpha = near - 0.02f), behind) < 4.5)
    }

    @Test
    fun artworkNotReadYetIsTreatedAsWhite() {
        assertEquals(
            behindLyrics(glass, BackdropStyle.ARTWORK, loaded(1f)),
            behindLyrics(glass, BackdropStyle.ARTWORK, ArtworkStatus.Loading(previous = null)),
        )
    }

    @Test
    fun overTheTonalBackdropEveryPaletteReads() {
        val seeds = (0 until 24).map { Hct.from(it * 15.0, 48.0, 50.0).toInt() } + listOf(0xFF000000, 0xFFFFFFFF, 0xFF808080).map { it.toInt() }
        seeds.forEach { seed ->
            val colors = casaColors(artworkPalette(seed), SurfaceStyle.TONAL)
            val behind = behindLyrics(colors, BackdropStyle.TONAL, ArtworkStatus.None)
            val near = nearAlpha(colors.text, behind)
            assertTrue(contrast(colors.text, behind) >= 4.5, "current, seed $seed")
            assertTrue(contrast(colors.text.copy(alpha = near), behind) >= 4.5, "near at $near, seed $seed")
        }
    }
}
