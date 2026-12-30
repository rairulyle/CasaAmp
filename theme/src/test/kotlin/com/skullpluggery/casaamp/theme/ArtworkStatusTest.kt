package com.skullpluggery.casaamp.theme

import kotlin.test.Test
import kotlin.test.assertEquals

class ArtworkStatusTest {
    private val first = ArtworkLook(palette = artworkPalette(0xFF336699.toInt()))
    private val second = ArtworkLook(palette = artworkPalette(0xFF993366.toInt()))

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
}
