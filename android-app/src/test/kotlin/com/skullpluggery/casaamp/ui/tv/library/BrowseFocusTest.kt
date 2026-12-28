package com.skullpluggery.casaamp.ui.tv.library

import com.skullpluggery.casaamp.core.library.BrowsePlace
import com.skullpluggery.casaamp.core.library.PagedList
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class BrowseFocusTest {
    private val items = listOf(MediaItem(itemId = "1", uri = "files://track/1", mediaType = MediaType.TRACK))

    private fun step(visit: Int, page: PagedList.State<MediaItem>) = BrowsePlace(visit, listOf("Files"), page).step

    private val providers = step(0, PagedList.State(items, endReached = true))
    private val loading = step(1, PagedList.State(loading = true))
    private val listed = step(1, PagedList.State(items))

    @Test
    fun theHolderHasFocusFromTheOldRowUntilTheNewOneShows() {
        assertEquals(FocusKeeper.Content, focusKeeper(shown = providers, next = providers))
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = providers, next = loading))
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = loading, next = loading))
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = loading, next = listed))
        assertEquals(FocusKeeper.Content, focusKeeper(shown = listed, next = listed))
    }

    @Test
    fun goingBackUpPassesThroughTheHolderToo() {
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = listed, next = providers))
    }

    @Test
    fun anEmptyFolderKeepsItAndRetryTakesIt() {
        val empty = step(1, PagedList.State(endReached = true))
        val failed = step(1, PagedList.State(failed = true))
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = empty, next = empty))
        assertEquals(FocusKeeper.Content, focusKeeper(shown = failed, next = failed))
        assertEquals(FocusKeeper.Holder, focusKeeper(shown = failed, next = loading))
    }

    @Test
    fun anotherPageOfTheSameFolderMovesNothing() {
        assertEquals(listed, step(1, PagedList.State(items + items.single().copy(uri = "files://track/2"), loading = true)))
        assertEquals(listed, step(1, PagedList.State(items, failed = true)))
    }
}
