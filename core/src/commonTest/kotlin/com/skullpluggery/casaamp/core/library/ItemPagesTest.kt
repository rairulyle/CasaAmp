package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaImage
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Metadata
import com.skullpluggery.casaamp.core.model.ProviderMapping
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemPagesTest {
    private val artist = MediaItem(itemId = "7", provider = "library", name = "The Lanterns", uri = "library://artist/7", mediaType = MediaType.ARTIST)
    private val guest = artist.copy(itemId = "8", name = "Guest", uri = "library://artist/8")
    private val album = MediaItem(itemId = "3", provider = "library", name = "Midnight Avenue", uri = "library://album/3", mediaType = MediaType.ALBUM)
    private val track = MediaItem(itemId = "2", provider = "library", mediaType = MediaType.TRACK, artists = listOf(artist, guest), album = album)

    @Test fun aTrackOpensItsFirstArtistAndItsAlbum() {
        assertEquals(artist, track.artistPage)
        assertEquals(album, track.albumPage)
    }

    @Test fun onlyATrackHasATrackPage() {
        assertEquals(track.copy(artists = emptyList(), album = null), track.trackPage)
        assertNull(album.trackPage)
    }

    @Test fun aReferenceKeepsTheArtworkAndNothingElse() {
        val image = MediaImage(path = "cover.jpg", proxyId = "abc")
        val full = album.copy(metadata = Metadata(images = listOf(image)), favorite = true, year = 1983, artists = listOf(artist))
        assertEquals(album.copy(image = image), track.copy(album = full).albumPage)
    }

    @Test fun nothingOpensWithoutAReference() {
        val radio = MediaItem(itemId = "1", provider = "library", mediaType = MediaType.RADIO)
        assertNull(radio.artistPage)
        assertNull(radio.albumPage)
        assertNull(track.copy(artists = listOf(artist.copy(itemId = ""))).artistPage)
        assertNull(track.copy(album = album.copy(provider = "")).albumPage)
        assertNull(track.copy(album = album.copy(mediaType = MediaType.UNKNOWN)).albumPage)
    }

    @Test fun aReferenceKnownOnlyByAnExternalIdDoesNotOpen() {
        val external = track.copy(
            itemId = "musicbrainz_recordingid:0b1f6c9e",
            provider = "external",
            artists = listOf(artist, guest.copy(itemId = "musicbrainz_artistid:7d2a", provider = "external")),
            album = album.copy(itemId = "musicbrainz_albumid:3c4d", provider = "external"),
        )
        assertEquals(artist, external.artistPage)
        assertNull(external.albumPage)
        assertNull(external.trackPage)
        assertNull(external.copy(artists = external.artists.drop(1)).artistPage)
    }

    @Test fun anItemIsTheSameUnderAnyOfItsIds() {
        val mapped = artist.copy(providerMappings = listOf(ProviderMapping(itemId = "sp-7", providerDomain = "spotify", providerInstance = "spotify--a")))
        assertTrue(mapped.isSameItemAs(artist))
        assertTrue(mapped.isSameItemAs(artist.copy(itemId = "sp-7", provider = "spotify--a")))
        assertTrue(mapped.isSameItemAs(artist.copy(itemId = "sp-7", provider = "spotify")))
        assertFalse(mapped.isSameItemAs(artist.copy(itemId = "7", provider = "spotify--a")))
        assertFalse(mapped.isSameItemAs(album.copy(itemId = "7")))
        assertFalse(mapped.isSameItemAs(guest))
    }
}
