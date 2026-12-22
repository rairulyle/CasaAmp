package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class PageActionsTest {
    private val artist = MediaItem(itemId = "7", provider = "library", name = "The Example Band", mediaType = MediaType.ARTIST)
    private val album = MediaItem(itemId = "3", provider = "library", name = "Quiet Hours", mediaType = MediaType.ALBUM)
    private val track = MediaItem(itemId = "2", provider = "library", mediaType = MediaType.TRACK, artists = listOf(artist), album = album)

    private fun labels(track: MediaItem, page: MediaItem?) = pageActions(track, page) {}.map { it.label }

    @Test fun aTrackOffersItsAlbumThenItsArtist() {
        val opened = mutableListOf<MediaItem>()
        val playlist = MediaItem(itemId = "1", provider = "library", mediaType = MediaType.PLAYLIST)
        listOf(null, playlist).forEach { assertEquals(listOf(R.string.action_go_to_album, R.string.action_go_to_artist), labels(track, it)) }
        pageActions(track, page = null, open = opened::add).forEach { it.onClick() }
        assertEquals(listOf(album, artist), opened)
    }

    @Test fun thePageTheRowIsOnIsNotOffered() {
        assertEquals(listOf(R.string.action_go_to_artist), labels(track, album))
        assertEquals(listOf(R.string.action_go_to_album), labels(track, artist))
        assertEquals(listOf(R.string.action_go_to_album, R.string.action_go_to_artist), labels(track, artist.copy(itemId = "8")))
    }

    @Test fun nothingToOpenIsLeftOut() {
        assertEquals(listOf(R.string.action_go_to_artist), labels(track.copy(album = null), page = null))
        assertEquals(emptyList(), labels(track.copy(album = null, artists = emptyList()), page = null))
    }
}
