package com.skullpluggery.casaamp.ui.common

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.update.AppRelease
import com.skullpluggery.casaamp.core.update.AppReleases
import com.skullpluggery.casaamp.core.update.ReleaseSite
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NewReleaseViewModelTest {
    private var listed: List<AppRelease>? = listOf(AppRelease("0.2.0", "## New", "https://example.com/tag"))

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(site: ReleaseSite? = ReleaseSite.github) =
        NewReleaseViewModel(AppReleases("0.1.0", site, MapSettings(), { true }, { true }, { listed }, { 1_000_000_000_000 }))

    @Test fun aCheckOnRequestFindsItAlsoAfterItWasDeclined() = runTest {
        val model = viewModel()
        model.show(checkNotNull(model.due()))
        model.decline()
        assertNull(model.due())
        var found = 0
        model.checkNow { found++ }
        assertEquals(1, found)
        assertNull(model.checkNote.value)
        listed = emptyList()
        model.checkNow { found++ }
        assertEquals(R.string.settings_check_up_to_date, model.checkNote.value)
        listed = null
        model.checkNow { found++ }
        assertEquals(R.string.settings_check_failed, model.checkNote.value)
        assertEquals(1, found)
        model.forgetCheck()
        assertNull(model.checkNote.value)
    }

    @Test fun aBuildThatOffersNoneDoesNothing() = runTest {
        val model = viewModel(site = null)
        assertFalse(model.offered)
        assertNull(model.due())
    }
}
