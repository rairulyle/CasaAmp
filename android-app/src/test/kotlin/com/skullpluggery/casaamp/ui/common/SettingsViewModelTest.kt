package com.skullpluggery.casaamp.ui.common

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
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
    private val switched = mutableListOf<Boolean>()
    private val speakerName = MutableStateFlow("Den")

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): SettingsViewModel {
        val client = MaClient(sockets = { error("Settings tests open no connection") }, scope = backgroundScope)
        val session = MaSession(client, SettingsSessionStore(MapSettings()), "CasaAmp test", backgroundScope)
        return SettingsViewModel(
            session,
            preferences,
            speakerName,
            renameSpeaker = { name -> (name.isNotBlank()).also { if (it) speakerName.value = name } },
            switchSpeaker = { switched += it },
            serverSource = { emptyFlow() },
            confirmServer = { false },
        )
            .also { runCurrent() }
    }

    @Test
    fun choosingALookStoresItAndUpdatesTheState() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(NowPlayingLook.COVER, viewModel.nowPlayingLook.value)
        viewModel.setNowPlayingLook(NowPlayingLook.VINYL)
        assertEquals(NowPlayingLook.VINYL, viewModel.nowPlayingLook.value)
        assertEquals(NowPlayingLook.VINYL, Preferences(settings).nowPlayingLook.value)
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

    @Test
    fun togglingLyricsAndReduceEffectsStoresThem() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(true, viewModel.showLyrics.value)
        assertEquals(false, viewModel.reduceEffects.value)
        viewModel.setShowLyrics(false)
        viewModel.setReduceEffects(true)
        runCurrent()
        assertEquals(false, viewModel.showLyrics.value)
        assertEquals(true, viewModel.reduceEffects.value)
        assertEquals(false, Preferences(settings).showLyrics.value)
        assertEquals(true, Preferences(settings).reduceEffects.value)
    }

    @Test
    fun renamingGoesToTheSpeakerAndReportsWhetherItWasTaken() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(true, viewModel.rename("Study"))
        assertEquals("Study", viewModel.speakerName.value)
        assertEquals(false, viewModel.rename(" "))
        assertEquals("Study", viewModel.speakerName.value)
    }

    @Test
    fun switchingTheSpeakerIsLeftToTheSpeaker() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(true, viewModel.useAsSpeaker.value)
        viewModel.setUseAsSpeaker(false)
        assertEquals(listOf(false), switched)
        assertEquals(true, viewModel.useAsSpeaker.value)
    }

    @Test
    fun anAddressChangeShowsCheckingThenWhyItFailed() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(SettingsViewModel.AddressCheck.Idle, viewModel.addressCheck.value)
        viewModel.changeAddress("music.example.com")
        assertEquals(SettingsViewModel.AddressCheck.Checking, viewModel.addressCheck.value)
        runCurrent()
        assertEquals(SettingsViewModel.AddressCheck.Failed(ChangeAddressError.NOT_SIGNED_IN), viewModel.addressCheck.value)
    }

    @Test
    fun forgettingAnAddressFailureLeavesARunningCheckAlone() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.changeAddress("music.example.com")
        viewModel.forgetAddressFailure()
        assertEquals(SettingsViewModel.AddressCheck.Checking, viewModel.addressCheck.value)
        runCurrent()
        viewModel.forgetAddressFailure()
        assertEquals(SettingsViewModel.AddressCheck.Idle, viewModel.addressCheck.value)
    }
}
