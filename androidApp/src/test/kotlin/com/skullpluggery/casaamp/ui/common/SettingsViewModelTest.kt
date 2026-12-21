package com.skullpluggery.casaamp.ui.common

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.theme.Themes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = MapSettings()
    private val preferences = Preferences(settings)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): SettingsViewModel {
        val client = MaClient(sockets = { error("Settings tests open no connection") }, scope = backgroundScope)
        val session = MaSession(client, SettingsSessionStore(MapSettings()), "CasaAmp test", backgroundScope)
        return SettingsViewModel(session, preferences).also { runCurrent() }
    }

    @Test
    fun showsTheStoredTheme() = runTest(dispatcher) {
        preferences.setTheme("vinyl")
        assertEquals("vinyl", viewModel().theme.value)
    }

    @Test
    fun choosingAThemeStoresItAndUpdatesTheState() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.chooseTheme("dynamic")
        runCurrent()
        assertEquals("dynamic", viewModel.theme.value)
        assertEquals("dynamic", preferences.theme.value)
        assertEquals("dynamic", Preferences(settings).theme.value)
    }

    @Test
    fun anUnknownStoredThemeShowsTheDefault() = runTest(dispatcher) {
        preferences.setTheme("sepia")
        assertEquals(Themes.default.id, viewModel().theme.value)
    }

    @Test
    fun listsOnlyDynamicAndVinyl() = runTest(dispatcher) {
        assertEquals(listOf("dynamic", "vinyl"), viewModel().themes.map { it.id })
    }

    @Test
    fun aStoredGlassShowsDynamic() = runTest(dispatcher) {
        preferences.setTheme("glass")
        assertEquals("dynamic", viewModel().theme.value)
    }

    @Test
    fun showsTheStoredMatchOutput() = runTest(dispatcher) {
        assertEquals(true, viewModel().matchOutput.value)
        preferences.setMatchOutput(false)
        assertEquals(false, viewModel().matchOutput.value)
    }

    @Test
    fun togglingMatchOutputStoresIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.setMatchOutput(false)
        runCurrent()
        assertEquals(false, viewModel.matchOutput.value)
        assertEquals(false, Preferences(settings).matchOutput.value)
        viewModel.setMatchOutput(true)
        runCurrent()
        assertEquals(true, viewModel.matchOutput.value)
    }
}
