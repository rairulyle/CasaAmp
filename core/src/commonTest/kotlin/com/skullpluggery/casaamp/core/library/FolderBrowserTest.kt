package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun folder(path: String, name: String) =
    MediaItem(itemId = name, name = name, uri = path.replace("://", "://folder/"), mediaType = MediaType.FOLDER, path = path)

private fun track(id: Int) = MediaItem(itemId = "$id", name = "Track $id", uri = "files://track/$id", mediaType = MediaType.TRACK)

class FolderBrowserTest {
    private val files = folder("files://", "Files")
    private val shanties = folder("files://Shanties", "Shanties")
    private val tree = mapOf("files://" to listOf(shanties, folder("files://Empty", "Empty")), "files://Shanties" to (1..5).map(::track), "files://Empty" to emptyList())
    private var providers: () -> List<MediaItem> = { listOf(files) }
    private var fails = false
    private val asked = mutableListOf<Pair<String, Int>>()
    private val browser = FolderBrowser(pageSize = 3, readRoot = { providers() }) { path ->
        { offset, limit ->
            asked += path to offset
            if (fails) throw MaException(1, null)
            tree.getValue(path).drop(offset).take(limit).let { Page(it, it.size) }
        }
    }

    private suspend fun place() = browser.place.first()

    private suspend fun open(folder: MediaItem) = browser.open(folder).also { if (it) browser.loadMore() }

    @Test fun isOfferedOnceAProviderHasFolders() = runTest {
        assertNull(browser.offered.first())
        assertTrue(place().page.loading)
        browser.refresh()
        assertEquals(true, browser.offered.first())
        assertEquals(listOf(files), place().page.items)
        assertFalse(place().inFolder)
        providers = { throw MaException(1, null) }
        browser.refresh()
        assertEquals(true, browser.offered.first())
        assertFalse(place().page.failed)
        providers = { emptyList() }
        browser.refresh()
        assertEquals(false, browser.offered.first())
    }

    @Test fun providersThatCouldNotBeReadAreAskedForAgain() = runTest {
        providers = { throw MaException(1, null) }
        browser.refresh()
        assertTrue(place().page.failed)
        assertNull(browser.offered.first())
        providers = { listOf(files) }
        browser.loadMore()
        assertEquals(listOf(files), place().page.items)
        assertFalse(place().page.failed)
    }

    @Test fun goesDownAndBackUpWithoutLoadingAgain() = runTest {
        browser.refresh()
        open(files)
        val above = place()
        assertEquals(listOf("Files"), above.names)
        open(shanties)
        browser.loadMore()
        assertEquals(listOf("Files", "Shanties"), place().names)
        assertEquals((1..5).map(::track), place().page.items)
        browser.up()
        assertEquals(above, place())
        browser.up()
        assertEquals(listOf(files), place().page.items)
        browser.up()
        assertFalse(place().inFolder)
        assertEquals(listOf("files://" to 0, "files://Shanties" to 0, "files://Shanties" to 3), asked)
    }

    @Test fun aSecondPressOnTheSameRowOpensNothing() = runTest {
        browser.refresh()
        assertTrue(open(files))
        assertFalse(open(files))
        assertEquals(listOf("Files"), place().names)
    }

    @Test fun aFolderOpenedAgainIsAnotherVisit() = runTest {
        browser.refresh()
        open(files)
        val first = place().visit
        browser.up()
        open(files)
        assertTrue(place().visit != first)
    }

    @Test fun anEmptyFolderHasEndedWithoutItems() = runTest {
        browser.refresh()
        open(files)
        open(place().page.items.last())
        assertTrue(place().page.endReached)
        assertEquals(emptyList(), place().page.items)
    }

    @Test fun pagesWithNothingToListAreSkipped() = runTest {
        val browser = FolderBrowser(pageSize = 3, readRoot = { listOf(files) }) {
            { offset, _ -> if (offset < 6) Page(emptyList(), 3) else Page(listOf(track(1)), 1) }
        }
        browser.refresh()
        browser.open(files)
        browser.loadMore()
        assertEquals(listOf(track(1)), browser.place.first().page.items)
    }

    @Test fun aFolderThatFailedLoadsAgain() = runTest {
        browser.refresh()
        fails = true
        open(files)
        assertTrue(place().page.failed)
        fails = false
        browser.retryFailed()
        assertEquals(2, place().page.items.size)
        browser.retryFailed()
        assertEquals(2, asked.size)
    }
}
