package com.skullpluggery.casaamp.ui.common

import androidx.lifecycle.viewModelScope
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.server.DiscoveredServer
import com.skullpluggery.casaamp.core.session.ChangeAddressError
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.StoredAccounts
import com.skullpluggery.casaamp.core.session.StoredSession
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val HOME = "https://music.example.com"
private const val OTHER = "https://other.example.com"
private const val PLAIN = "http://192.0.2.20:8095"

/* Answers every call with "authenticated". */
private class AcceptingSocket : MaSocket {
    private val frames = Channel<String>(Channel.UNLIMITED).apply { trySend("""{"server_id":"srv","server_version":"2.10.16","schema_version":65}""") }
    override val incoming = frames.receiveAsFlow()

    override suspend fun send(text: String) {
        val id = Json.parseToJsonElement(text).jsonObject.getValue("message_id")
        frames.send("""{"message_id":$id,"result":{"authenticated":true}}""")
    }

    override suspend fun close() {
        frames.close()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = MapSettings()
    private val preferences = Preferences(settings)
    private val switched = mutableListOf<Boolean>()
    private val speakerName = MutableStateFlow("Den")
    private val ownNowPlaying = MutableStateFlow<NowPlaying?>(null)
    private val heldNames = mutableListOf<String>()
    private var heldNameFailure: Exception? = null

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.signedInSession(baseUrl: String, sockets: MaSocketFactory): MaSession {
        val store = SettingsSessionStore(MapSettings())
        store.save(StoredSession(baseUrl, "dev", "tok-1", "srv").let { StoredAccounts(listOf(it), it.id) })
        return MaSession(MaClient(sockets, backgroundScope), store, "CasaAmp test", backgroundScope).also { it.start(); runCurrent() }
    }

    private fun TestScope.signedOutSession() = MaSession(
        MaClient(sockets = { error("Settings tests open no connection") }, scope = backgroundScope),
        SettingsSessionStore(MapSettings()),
        "CasaAmp test",
        backgroundScope,
    )

    private fun TestScope.viewModel(session: MaSession = signedOutSession(), found: List<DiscoveredServer> = emptyList()): SettingsViewModel =
        SettingsViewModel(
            session,
            preferences,
            speakerName,
            ownNowPlaying,
            speakerNameFixed = flowOf(false),
            renameSpeaker = { name -> (name.isNotBlank()).also { if (it) speakerName.value = name } },
            replaceHeldName = { name ->
                heldNames += name
                heldNameFailure?.let { throw it }
            },
            switchSpeaker = { switched += it },
            serverSource = { found.asFlow() },
            confirmServer = { true },
            localNetwork = LocalNetworkPermission(MapSettings()) { LocalNetworkAccess.NOT_NEEDED },
        ).also { runCurrent() }

    @Test
    fun choosingALookStoresItAndUpdatesTheState() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(NowPlayingLook.COVER, viewModel.nowPlayingLook.value)
        viewModel.setNowPlayingLook(NowPlayingLook.VINYL)
        assertEquals(NowPlayingLook.VINYL, viewModel.nowPlayingLook.value)
        assertEquals(NowPlayingLook.VINYL, Preferences(settings).nowPlayingLook.value)
    }

    @Test
    fun choosingALyricsLookStoresItAndUpdatesTheState() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(LyricsLook.CLASSIC, viewModel.lyricsLook.value)
        viewModel.setLyricsLook(LyricsLook.SPOTLIGHT)
        assertEquals(LyricsLook.SPOTLIGHT, viewModel.lyricsLook.value)
        assertEquals(LyricsLook.SPOTLIGHT, Preferences(settings).lyricsLook.value)
    }

    @Test
    fun showsTheStoredMatchOutput() = runTest(dispatcher) {
        assertEquals(true, viewModel().matchOutput.value)
        preferences.setMatchOutput(false)
        assertEquals(false, viewModel().matchOutput.value)
    }

    @Test
    fun highSampleRatesAreOffUntilChosenAndThenStored() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals(false, viewModel.highSampleRates.value)
        viewModel.setHighSampleRates(true)
        assertEquals(true, viewModel.highSampleRates.value)
        assertEquals(true, Preferences(settings).highSampleRates.value)
    }

    @Test
    fun choosingAStreamFormatStoresIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.setStreamFormat(StreamFormat.PCM)
        assertEquals(StreamFormat.PCM, viewModel.streamFormat.value)
        assertEquals(StreamFormat.PCM, Preferences(settings).streamFormat.value)
        viewModel.setPrefer24Bit(false)
        assertEquals(false, viewModel.prefer24Bit.value)
        assertEquals(false, Preferences(settings).prefer24Bit.value)
    }

    @Test
    fun steppingTheSpeakerDelayStoresIt() = runTest(dispatcher) {
        val viewModel = viewModel()
        repeat(3) { viewModel.stepSpeakerDelay(up = true) }
        viewModel.stepSpeakerDelay(up = false)
        assertEquals(20, viewModel.speakerDelayMs.value)
        assertEquals(20, Preferences(settings).speakerDelayMs.value)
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
        assertEquals(true, viewModel.rename("Study")); runCurrent()
        assertEquals("Study", viewModel.speakerName.value)
        assertEquals(false, viewModel.rename(" "))
        assertEquals("Study", viewModel.speakerName.value)
        runCurrent()
        assertEquals(listOf("Study"), heldNames)
        assertEquals(null, viewModel.renameFailure.value)
    }

    @Test
    fun theSpeakersNameIsTheOneMusicAssistantShows() = runTest(dispatcher) {
        val viewModel = viewModel()
        assertEquals("Den", viewModel.speakerName.value)
        ownNowPlaying.value = previewNowPlaying.copy(speakerName = "Lounge"); runCurrent()
        assertEquals("Lounge", viewModel.speakerName.value)
        viewModel.rename("Study"); runCurrent()
        assertEquals("Lounge", viewModel.speakerName.value)
        ownNowPlaying.value = null; runCurrent()
        assertEquals("Study", viewModel.speakerName.value)
    }

    @Test
    fun aNameMusicAssistantDidNotTakeSaysSoUntilTheNextOne() = runTest(dispatcher) {
        val viewModel = viewModel()
        heldNameFailure = NotConnectedException()
        viewModel.rename("Study"); runCurrent()
        assertEquals(R.string.playback_not_connected, viewModel.renameFailure.value)
        heldNameFailure = MaException(errorCode = 22, details = null)
        viewModel.rename("Attic"); runCurrent()
        assertEquals(null, viewModel.renameFailure.value)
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

    private fun TestScope.offeredTo(sessionAt: String): List<String> {
        val found = listOf(
            DiscoveredServer(serverId = "srv", name = "Home", baseUrl = "http://192.0.2.20:8095", version = null),
            DiscoveredServer(serverId = "srv-2", name = "Den", baseUrl = "http://192.0.2.21:8095", version = null),
        )
        val viewModel = viewModel(signedInSession(sessionAt) { AcceptingSocket() }, found)
        viewModel.findServers()
        runCurrent()
        return viewModel.servers.value.servers.map { it.baseUrl }
    }

    @Test
    fun theSignedInServerIsOfferedAtAnUnencryptedAddressToo() = runTest(dispatcher) {
        assertEquals(listOf("http://192.0.2.20:8095"), offeredTo("http://192.0.2.10:8095"))
        assertEquals(listOf("http://192.0.2.20:8095"), offeredTo(HOME))
    }

    @Test
    fun anAddressThatWantsACertificateIsTriedAgainWithTheOneChosen() = runTest(dispatcher) {
        lateinit var session: MaSession
        session = signedInSession(PLAIN) { url ->
            if (url.startsWith("wss") && session.certificateFor("music.example.com:443") == null) throw ClientCertificateRequiredException()
            AcceptingSocket()
        }
        val viewModel = viewModel(session)
        assertEquals(false, viewModel.certificateWanted.value)
        viewModel.changeAddress(HOME); runCurrent()
        assertEquals(true, viewModel.certificateWanted.value)
        assertEquals(HOME, viewModel.certificateFor)
        viewModel.certificateChosen("home"); runCurrent()
        assertEquals(HOME, assertIs<SessionState.Ready>(session.state.value).baseUrl)
        assertEquals("home" to false, viewModel.clientCertificate.value to viewModel.certificateWanted.value)
        viewModel.removeCertificate(); runCurrent()
        assertEquals(null to true, viewModel.clientCertificate.value to viewModel.certificateWanted.value)
        viewModel.certificateChosen("home"); runCurrent()
        assertEquals("home" to false, viewModel.clientCertificate.value to viewModel.certificateWanted.value)
    }

    private val asks = SettingsViewModel.AddressCheck.Failed(ChangeAddressError.NOT_ENCRYPTED)

    private fun TestScope.encrypted(opened: MutableList<String>): Pair<SettingsViewModel, MaSession> {
        val session = signedInSession(HOME) { url -> AcceptingSocket().also { opened += url } }
        return viewModel(session).also { opened.clear() } to session
    }

    @Test
    fun anUnencryptedAddressIsUsedOnlyOnceConfirmed() = runTest(dispatcher) {
        val opened = mutableListOf<String>()
        val (viewModel, session) = encrypted(opened)
        viewModel.changeAddress(PLAIN)
        runCurrent()
        assertEquals(asks, viewModel.addressCheck.value)
        viewModel.changeAddress(PLAIN)
        runCurrent()
        assertEquals(asks, viewModel.addressCheck.value)
        assertEquals(emptyList(), opened)
        viewModel.changeAddress(PLAIN, confirmed = true)
        runCurrent()
        assertEquals(SettingsViewModel.AddressCheck.Idle, viewModel.addressCheck.value)
        assertEquals(PLAIN, assertIs<SessionState.Ready>(session.state.value).baseUrl)
    }

    @Test
    fun aConfirmationCountsOnlyForTheAddressAskedAbout() = runTest(dispatcher) {
        val opened = mutableListOf<String>()
        val (viewModel, _) = encrypted(opened)
        viewModel.changeAddress(PLAIN, confirmed = true)
        runCurrent()
        assertEquals(asks, viewModel.addressCheck.value)
        viewModel.changeAddress("http://192.0.2.21:8095", confirmed = true)
        runCurrent()
        assertEquals(asks, viewModel.addressCheck.value)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aCancelledQuestionIsAskedAgain() = runTest(dispatcher) {
        val opened = mutableListOf<String>()
        val (viewModel, _) = encrypted(opened)
        viewModel.changeAddress(PLAIN)
        runCurrent()
        viewModel.forgetAddressFailure()
        assertEquals(SettingsViewModel.AddressCheck.Idle, viewModel.addressCheck.value)
        viewModel.changeAddress(PLAIN, confirmed = true)
        runCurrent()
        assertEquals(asks, viewModel.addressCheck.value)
        assertEquals(emptyList(), opened)
    }

    /* The check of the new address passes, and the session's own connection then never gets there. */
    @Test
    fun leavingSettingsDuringAnAddressChangeStillGoesBackToTheOldAddress() = runTest(dispatcher) {
        var opensAtOther = 0
        val session = signedInSession(HOME) { url -> if ("other" in url && ++opensAtOther > 1) awaitCancellation() else AcceptingSocket() }
        val viewModel = viewModel(session)
        viewModel.changeAddress(OTHER)
        runCurrent()
        assertEquals(OTHER, session.state.value.baseUrl)
        viewModel.viewModelScope.cancel()
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(HOME, assertIs<SessionState.Ready>(session.state.value).baseUrl)
    }
}
