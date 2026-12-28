package com.skullpluggery.casaamp.ui.tv.library

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.EmptyItems
import com.skullpluggery.casaamp.core.library.ItemPlace
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun items(type: MediaType, count: Int) = (1..count).map { MediaItem(itemId = "$it", uri = "files://${type.name}/$it", mediaType = type) }

class BrowseContentTest {
    private val actions = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, PlaylistChoice({ null }) { _, _ -> })

    @Test
    fun foldersAndTracksHaveALineEachAndCardsShareOne() {
        val folders = items(MediaType.FOLDER, 2)
        val tracks = items(MediaType.TRACK, 1)
        val albums = items(MediaType.ALBUM, 7)
        val lines = browseLines(folders + albums + tracks + items(MediaType.PODCAST_EPISODE, 1), columns = 3)
        assertEquals(listOf(1, 1, 3, 3, 1, 1, 1), lines.map { it.items.size })
        assertEquals(listOf(false, false, true, true, true, false, false), lines.map { it.cards })
        assertEquals(folders + albums + tracks, lines.flatMap { it.items }.dropLast(1))
    }

    @Test
    fun aNextPageFillsTheLastLineAndKeepsItsKey() {
        val albums = items(MediaType.ALBUM, 5)
        val before = browseLines(albums.take(4), columns = 3)
        val after = browseLines(albums, columns = 3)
        assertEquals(before.map { it.key }, after.map { it.key })
        assertEquals(listOf(3, 2), after.map { it.items.size })
    }

    @Test
    fun onlyAFolderTheServerCanPlayHasActions() {
        val folder = items(MediaType.FOLDER, 1).single()
        assertEquals(emptyList(), folderActions(folder.copy(isPlayable = false), EmptyItems(), actions, play = {}))
        val played = mutableListOf<MediaItem>()
        val offered = folderActions(folder, EmptyItems(), actions, play = played::add)
        assertEquals(listOf(R.string.action_play, R.string.action_play_next, R.string.action_add_to_queue, R.string.action_shuffle), offered.map { it.label })
        offered.first().onClick()
        assertEquals(listOf(folder), played)
    }

    @Test
    fun aFolderKnownToBeEmptyHasNoActions() {
        val folder = items(MediaType.FOLDER, 1).single().copy(path = "files://Crate")
        val empty = EmptyItems(found = mapOf(ItemPlace(MediaType.FOLDER, "files", "Crate") to true))
        assertEquals(emptyList(), folderActions(folder, empty, actions, play = {}))
        assertEquals(4, folderActions(folder.copy(path = "files://Shelf"), empty, actions, play = {}).size)
    }

    @Test
    fun backGoesUpFromTheContentOfAFolder() {
        assertTrue(backGoesUp(inFolder = true, inContent = true, touch = false))
        assertTrue(backGoesUp(inFolder = true, inContent = false, touch = true))
        assertFalse(backGoesUp(inFolder = true, inContent = false, touch = false))
        assertFalse(backGoesUp(inFolder = false, inContent = true, touch = true))
    }
}
