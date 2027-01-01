package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.HomeRows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class HomeRowsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun withoutAServerTheRowsCannotBeReadAndAChangeIsNotSaved() = runTest(dispatcher) {
        val viewModel = HomeRowsViewModel(HomeRows(MaClient({ throw NotConnectedException() }, backgroundScope), decoding = dispatcher))
        assertEquals(Loadable.Loading, viewModel.ui.value.rows)
        viewModel.read()
        advanceUntilIdle()
        assertEquals(Loadable.Failed, viewModel.ui.value.rows)
        var told = 0
        backgroundScope.launch { viewModel.notSaved.collect { told++ } }
        runCurrent()
        repeat(2) {
            viewModel.show("library://folder/recently_played", false)
            advanceUntilIdle()
        }
        assertEquals(2, told, "every change that was not saved is told")
    }
}
