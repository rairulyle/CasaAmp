package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.LibraryChange
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun ready(seq: Int) = SessionState.Ready(ServerInfo("srv", "2.11.1", 65, "Home"), "demo", seq, "https://music.example.com")

@OptIn(ExperimentalCoroutinesApi::class)
class RowViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val row = HomeRow("recently_played", "recommendations", "Recently played", null)
    private val changes = MutableSharedFlow<LibraryChange>()
    private val session = MutableStateFlow<SessionState>(ready(1))

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun pagesThroughTheRow() = runTest(dispatcher) {
        val all = (1..LIBRARY_PAGE_SIZE + 5).map { MediaItem(itemId = "$it", name = "$it", uri = "library://album/$it") }
        val viewModel = RowViewModel(row, { offset, limit -> all.drop(offset).take(limit).let { Page(it, it.size) } }, session, changes)
        runCurrent()
        assertEquals(LIBRARY_PAGE_SIZE, viewModel.page.value.items.size)

        viewModel.loadMore()
        runCurrent()
        assertEquals(all, viewModel.page.value.items)
        assertTrue(viewModel.page.value.endReached)
    }

    @Test
    fun theRowFollowsTheLibrary() = runTest(dispatcher) {
        val all = (1..3).map { MediaItem(itemId = "$it", name = "$it", uri = "library://album/$it") }.toMutableList()
        val viewModel = RowViewModel(row, { offset, limit -> all.drop(offset).take(limit).let { Page(it, it.size) } }, session, changes)
        runCurrent()
        changes.emit(LibraryChange.Removed(all[1]))
        runCurrent()
        assertEquals(listOf("1", "3"), viewModel.page.value.items.map { it.itemId })
        all[1] = all[1].copy(itemId = "4", uri = "library://album/4")
        advanceTimeBy(1_001)
        assertEquals(all, viewModel.page.value.items)
    }

    @Test
    fun aFolderKeepsItsItemsAsTheyAre() = runTest(dispatcher) {
        val item = MediaItem(itemId = "1", name = "1", uri = "library://album/1", favorite = false)
        var reads = 0
        val viewModel = RowViewModel(row = null, { _, _ -> Page(listOf(item), 1).also { reads++ } }, session, changes)
        runCurrent()
        changes.emit(LibraryChange.Liked(item.copy(favorite = true)))
        advanceTimeBy(1_001)
        assertEquals(listOf(true), viewModel.page.value.items.map { it.favorite })
        assertEquals(1, reads)
    }

    @Test
    fun aFailedPageLoadsAgainAfterAReconnect() = runTest(dispatcher) {
        val item = MediaItem(itemId = "1", name = "1", uri = "library://album/1")
        var connected = false
        val viewModel = RowViewModel(row, { _, _ -> if (connected) Page(listOf(item), 1) else throw NotConnectedException() }, session, changes)
        runCurrent()
        assertTrue(viewModel.page.value.failed)

        connected = true
        session.value = ready(2)
        runCurrent()
        assertEquals(listOf(item), viewModel.page.value.items)
    }
}
