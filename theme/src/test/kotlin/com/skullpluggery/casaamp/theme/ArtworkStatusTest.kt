package com.skullpluggery.casaamp.theme

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ArtworkStatusTest {
    private object FakeBitmap : ImageBitmap {
        override val width = 1
        override val height = 1
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha = false
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(buffer: IntArray, startX: Int, startY: Int, width: Int, height: Int, bufferOffset: Int, stride: Int) = Unit
        override fun prepareToDraw() = Unit
    }

    private val first = ArtworkLook(FakeBitmap, textLuminance = 0.1f, centredTextLuminance = 0.1f, lyricsLuminance = 0.1f, palette = artworkPalette(0xFF336699.toInt()))
    private val second = ArtworkLook(FakeBitmap, textLuminance = 0.9f, centredTextLuminance = 0.9f, lyricsLuminance = 0.9f, palette = artworkPalette(0xFF993366.toInt()))

    @Test
    fun noArtworkIsNone() {
        assertEquals(ArtworkStatus.None, artworkStatus(url = null, latest = ArtworkReading("a", first)))
        assertEquals(ArtworkStatus.None, artworkStatus(url = null, latest = null))
    }

    @Test
    fun aReadTrackIsLoaded() {
        assertEquals(ArtworkStatus.Loaded(second), artworkStatus(url = "b", latest = ArtworkReading("b", second)))
    }

    @Test
    fun aNewTrackKeepsThePreviousLookUntilItsOwnIsRead() {
        assertEquals(ArtworkStatus.Loading(previous = first), artworkStatus(url = "b", latest = ArtworkReading("a", first)))
        assertEquals(ArtworkStatus.Loading(previous = null), artworkStatus(url = "b", latest = null))
    }

    @Test
    fun aFailedLoadIsNoArtwork() {
        assertEquals(ArtworkStatus.None, artworkStatus(url = "a", latest = ArtworkReading("a", null)))
        assertEquals(ArtworkStatus.Loading(previous = null), artworkStatus(url = "b", latest = ArtworkReading("a", null)))
    }

    @Test
    fun theBackdropHoldsThePreviousImageWhileTheNextLoads() {
        assertNull(ArtworkStatus.None.backdrop)
        assertNull(ArtworkStatus.Loading(previous = null).backdrop)
        assertSame(FakeBitmap, ArtworkStatus.Loading(previous = first).backdrop)
        assertSame(FakeBitmap, ArtworkStatus.Loaded(second).backdrop)
    }
}
