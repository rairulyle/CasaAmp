package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.library.FolderBrowser
import com.skullpluggery.casaamp.core.library.Page
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val SERVER = ServerInfo("srv", "2.10.16", 65, "Home")

private fun ready(seq: Int) = SessionState.Ready(SERVER, "demo", seq, "https://music.example.com")

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = MutableStateFlow<SessionState>(ready(1))
    private val providers = MutableStateFlow(1)
    private val files = MediaItem(itemId = "root", name = "Files", uri = "files://folder/", mediaType = MediaType.FOLDER, path = "files://")
    private val track = MediaItem(itemId = "1", name = "Track", uri = "files://track/1", mediaType = MediaType.TRACK)
    private var root = listOf(files)
    private var fails = false
    private var last = false
    private var readRoot: suspend () -> List<MediaItem> = { root }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = BrowseViewModel(
        browser = FolderBrowser(pageSize = 3, readRoot = { readRoot() }) { { _, _ -> if (fails) throw MaException(1, null) else Page(listOf(track), 1) } },
        providerChanges = providers,
        sessionState = session,
        storedSelected = last,
        storeSelected = { last = true },
    ).also { runCurrent() }

    @Test
    fun theTabComesAndGoesWithTheProvidersThatHaveFolders() = runTest(dispatcher) {
        root = emptyList()
        val viewModel = viewModel()
        assertFalse(viewModel.tab.value.offered)
        root = listOf(files)
        providers.value++
        runCurrent()
        assertTrue(viewModel.tab.value.offered)
        viewModel.select()
        runCurrent()
        assertTrue(viewModel.tab.value.selected)
        root = emptyList()
        providers.value++
        runCurrent()
        assertFalse(viewModel.tab.value.selected)
    }

    @Test
    fun theTabThatWasOpenLastShowsAtOnceAtTheProviders() = runTest(dispatcher) {
        viewModel().run {
            assertFalse(last)
            select()
            open(files)
        }
        val told = CompletableDeferred<Unit>()
        readRoot = {
            told.await()
            root
        }
        val again = viewModel()
        assertTrue(again.tab.value.run { offered && selected && place.page.loading })
        told.complete(Unit)
        runCurrent()
        assertTrue(again.tab.value.selected)
        assertEquals(listOf(files), again.tab.value.place.page.items)
    }

    @Test
    fun theLastTabGivesWayWhenNoProviderHasFolders() = runTest(dispatcher) {
        last = true
        root = emptyList()
        val viewModel = viewModel()
        assertFalse(viewModel.tab.value.run { offered || selected })
        root = listOf(files)
        providers.value++
        runCurrent()
        assertTrue(viewModel.tab.value.run { offered && !selected })
    }

    @Test
    fun anotherTabLeavesTheFolderAsItWas() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.select()
        viewModel.open(files)
        runCurrent()
        val place = viewModel.tab.value.place
        assertEquals(listOf("Files") to listOf(track), place.names to place.page.items)
        viewModel.leave()
        runCurrent()
        assertFalse(viewModel.tab.value.selected)
        viewModel.select()
        runCurrent()
        assertEquals(place, viewModel.tab.value.place)
    }

    @Test
    fun aFolderThatFailedLoadsOnTheNextConnection() = runTest(dispatcher) {
        val viewModel = viewModel()
        fails = true
        viewModel.open(files)
        runCurrent()
        assertTrue(viewModel.tab.value.place.page.failed)
        fails = false
        session.value = ready(2)
        runCurrent()
        assertEquals(listOf(track), viewModel.tab.value.place.page.items)
    }
}
