package com.skullpluggery.casaamp.core.car

import com.skullpluggery.casaamp.core.library.SearchResults
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CarVoiceTest {
    private fun item(type: MediaType, name: String) = MediaItem(itemId = name, provider = "library", name = name, uri = "library://${type.name.lowercase()}/$name", mediaType = type)

    private val none = SearchResults(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    private val artist = item(MediaType.ARTIST, "Beyoncé")
    private val album = item(MediaType.ALBUM, "Lemonade")
    private val track = item(MediaType.TRACK, "Halo")
    private val station = item(MediaType.RADIO, "Night Radio")
    private val results = none.copy(artists = listOf(artist), albums = listOf(album), tracks = listOf(track), radio = listOf(station))

    @Test fun whatGoesByThatNameIsMeant() {
        assertEquals(artist, spokenPick(results, " beyonce "))
        assertEquals(album, spokenPick(results, "lemonade"))
        assertEquals(station, spokenPick(results, "Night radio"))
    }

    @Test fun otherwiseTheBestSong() = assertEquals(track, spokenPick(results, "halo by beyonce"))

    @Test fun theKindThatWasHeardGoesFirst() {
        assertEquals(album, spokenPick(results, "halo", MediaType.ALBUM))
        val another = item(MediaType.ALBUM, "Halo")
        assertEquals(another, spokenPick(results.copy(albums = listOf(album, another)), "halo", MediaType.ALBUM))
        assertEquals(track, spokenPick(results, "halo", MediaType.PLAYLIST))
    }

    @Test fun withoutASongAnythingFound() {
        assertEquals(station, spokenPick(none.copy(radio = listOf(station)), "something"))
        assertNull(spokenPick(none, "something"))
    }

    @Test fun whatCannotBePlayedIsNotPicked() =
        assertNull(spokenPick(none.copy(tracks = listOf(track.copy(available = false))), "halo"))
}
