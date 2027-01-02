package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.OutputProtocol
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.network.AddressPlace
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.Account
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInMark
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInOffer
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.update.AppBuild
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private const val DAY = 86_400_000L
private const val NOW = 100 * DAY
private const val TOKEN = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJsaXN0ZW5lciJ9.c2lnbmF0dXJlX29ubHk"

private const val TITLE = "Harbour Song"
private const val NEXT_TITLE = "Last Boat to Velmora"

/* Everything a person could be found by, or would not want to be read. */
private val secrets = listOf(
    "music.example.com", "8443", "example", "Quillfield House", "wren.calloway", "Wren Calloway", "marlo", "Marlo Quist", TOKEN, "Zoë's Den", "Attic Nook", "Garden Party",
    "ma-den", "ma-attic", "upa1b2c3", "Wren's Tidal", "x7Kq2", "Calloway SSO", "wren-certificate", "Zoë's Soundbar", "q-item-77", "192.0.2.7", "wren@mail.example",
)

class DiagnosticsReportTest {
    private val aliases = Aliases()
    private val providers = ProviderNames(
        byInstance = mapOf("tidal--x7Kq2" to "Wren's Tidal", "sonos--x7Kq2" to "Sonos"),
        byDomain = emptyMap(),
        domains = mapOf("tidal--x7Kq2" to "tidal", "sonos--x7Kq2" to "sonos", "spotify--a" to "spotify", "spotify--b" to "spotify"),
        music = setOf("tidal--x7Kq2", "spotify--a", "spotify--b"),
    )
    private val den = Player("ma-den", provider = "sonos--x7Kq2", type = "player", name = "Zoë's Den", playbackState = PlaybackState.PLAYING, groupMembers = listOf("ma-den", "ma-attic"), activeSource = "ma-den",
        supportedFeatures = listOf("volume_set", "pause"), outputProtocols = listOf(OutputProtocol("p1", "Wren's AirPlay", domain = "airplay")), activeOutputProtocol = "p1")
    private val attic = Player("ma-attic", provider = "airplay--x7Kq2", type = "player", name = "Attic Nook", available = false, syncedTo = "ma-den")
    private val phone = Player("upa1b2c3", provider = "sendspin", type = "player", name = "Garden Party", hideInUi = true, playbackState = PlaybackState.IDLE)
    private val flac = AudioFormat("flac", 96_000, 24, 2, "flac")
    private val details = StreamDetails(
        provider = "tidal--x7Kq2",
        audioFormat = flac,
        audioProcessing = AudioProcessing(
            inputFidelity = AudioFidelity(AudioQuality.HI_RES, true),
            queueProcessing = QueueProcessing(normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = -3.5), crossfadeMode = CrossfadeMode.DISABLED),
            outputs = listOf(OutputDetails(listOf("ma-den"), outputFormat = AudioFormat("flac", 48_000, 24, 2, "flac"), fidelity = AudioFidelity(AudioQuality.LOSSLESS, false))),
        ),
    )
    private val item = QueueItem("q-item-77", "ma-den", mediaItem = MediaItem("t1", name = TITLE, mediaType = MediaType.TRACK), streamDetails = details)
    private val queue = PlayerQueue("ma-den", active = true, displayName = "Zoë's Den", itemCount = 14, currentIndex = 3, state = PlaybackState.PLAYING, currentItem = item, crossfadeEnabled = false)
    private val server = ServerInfo("srv", "2.11.1", 140, name = "Quillfield House")
    private val output = OutputFormat(48_000, 16, fromDevice = true, device = OutputDevice("Zoë's Soundbar", OutputRoute.BLUETOOTH, 96_000, 24))

    private fun account(name: String, shown: String, active: Boolean) = Account(name, "https://music.example.com:8443", name, shown, "https://music.example.com:8443/wren.png", signedIn = true, active = active,
        clientCertificate = "wren-certificate", signInMark = SignInMark(SignInMethod.HOME_ASSISTANT, NOW - 12 * DAY))

    private fun report(
        session: SessionState = SessionState.Ready(server, "wren.calloway", 2, "https://music.example.com:8443"),
        place: AddressPlace? = AddressPlace.OVERLAY,
        vpn: Boolean = true,
        check: AddressCheck? = null,
        attempt: SignInAttempt? = null,
    ): DiagnosticsReport {
        aliases.item(TITLE)
        aliases.item(NEXT_TITLE)
        val ring = LogRing { NOW - 63_400 }
        listOf(
            "no answer from wss://music.example.com:8443/ws", "signed in as wren.calloway", "token $TOKEN", "Zoë's Den plays $NEXT_TITLE", "Attic Nook left", "Garden Party on port 8443",
            "write to wren@mail.example", "192.0.2.7 is Quillfield House", "Marlo Quist asked", "speaker#1, playing, item#1",
        ).forEach { ring.add("Test", it) }
        return DiagnosticsReport(
            takenAt = NOW,
            build = BuildFacts(AppBuild("0.1.0", 1, "debug", "f39db582", dirty = false, versionGiven = false), "the Android tools", listOf("car screens")),
            device = DeviceFacts("Box 4K", "Android 14 (API 34)", "television", LocalNetworkAccess.NOT_NEEDED, vpn, listOf(ReportRow("Battery saver", "off"))),
            session = session,
            accounts = listOf(account("wren.calloway", "Wren Calloway", active = true), account("marlo", "Marlo Quist", active = false)),
            place = place,
            connection = ConnectionHistory(NOW - 125_000, connections = 2, drops = 1, ConnectionFailure(ConnectionTrouble.NOT_A_WEBSOCKET, 502, "ProtocolException"), NOW - 130_000),
            roundTrip = RoundTrip(12, 8, 11, 40),
            offer = SignInOffer(inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant"), BrowserMethod("sso-1", "Calloway SSO"))),
            selected = den,
            ownPlayerId = "upa1b2c3",
            players = listOf(den, attic, phone),
            queues = mapOf("ma-den" to queue),
            playing = PlayingPath(PlayingStream(details, "ma-den", "ma-den", "ma-den"), null, checkNotNull(audioPathOf(details, "ma-den", "ma-den", null, providers, den))),
            lastStart = MusicStart("player_queues/play_media", NOW - 90_000, "playlist from spotify, replace", CallOutcome.Answered, 812.milliseconds, 1_900.milliseconds, 2_310.milliseconds, items = 312, source = "spotify"),
            lastCheck = check,
            lastSignIn = attempt,
            own = OwnSpeakerFacts(true, "Ready", "FLAC 24 bit", "Starved", NOW - 180_000, "Garden Party", StreamFormat.LOSSLESS, matchOutput = true, highSampleRates = false, output, LocalStage(null, output, 80, muted = false), listOf(ReportRow("Underruns", "2"))),
            providers = providers,
            aliases = aliases,
            crash = CrashRecord(NOW - 2 * DAY, "0.1.0", listOf("java.lang.IllegalStateException", "  at com.skullpluggery.casaamp.core.X.y:12"), listOf("-0:01.0 Playing: Zoë's Den plays $TITLE")),
            log = ring.lines.value,
        )
    }

    @Test
    fun nothingPrivateIsInTheReport() {
        val text = textOf(report().sections(includeTitles = false))
        assertEquals(emptyList(), (secrets + TITLE + NEXT_TITLE).filter { text.contains(it, ignoreCase = true) })
    }

    @Test
    fun titlesAreInItOnlyOnceAskedFor() {
        val text = textOf(report().sections(includeTitles = true))
        assertTrue("item#1: $TITLE" in text && "item#2: $NEXT_TITLE" in text)
        assertEquals(emptyList(), secrets.filter { text.contains(it, ignoreCase = true) })
    }

    @Test
    fun theFactsForTheFormAndTheReportItselfAreFreeOfThemToo() {
        val report = report()
        val told = "${problemPageOf(report.facts, null).url} $report"
        assertEquals(emptyList(), (secrets + TITLE).filter { told.contains(it, ignoreCase = true) || told.contains(percentEncoded(it), ignoreCase = true) })
        assertEquals(ProblemFacts("0.1.0 · dev · f39db582", "Box 4K, Android 14 (API 34), television", "2.11.1"), report.facts)
    }

    /* Compared whole, so nothing can be added unnoticed. */
    @Test
    fun theReportTellsWhatWasGoingOn() = assertEquals(
        """
        ## Build
        CasaAmp: 0.1.0 · dev · f39db582
        Build number: 1
        Installed by: the Android tools
        Made with: car screens

        ## Device
        Model: Box 4K
        System: Android 14 (API 34)
        Shown as: television
        Local network access: not needed on this version
        Battery saver: off

        ## Server
        Music Assistant: 2.11.1, schema 140
        Address: https, a name that leads to a VPN's own network
        Encrypted: yes
        Through the VPN: yes
        Client certificate: yes
        Connection: signed in, connected 2 min ago
        Connections: 2 since the app started, 1 dropped
        Last failure: NOT_A_WEBSOCKET, HTTP 502, ProtocolException, 2 min ago
        Round trip: 12 ms (min 8, median 11, max 40)

        ## Sign-in
        Signed in by: Home Assistant
        Token age: 12 days
        Server offers: password, Home Assistant, 1 other in the browser
        Accounts here: 2

        ## Playing
        Speaker: speaker#1, sonos player
        State: playing
        Group: leads speaker#2
        Can do: pause, volume_set
        Queue: 14 items, at 4, playing, repeat unknown, crossfade off
        Now: item#1, track
        Last start: player_queues/play_media, playlist from spotify, replace, 1 min ago
        How it went: answered after 812 ms, another item named after 1900 ms (1088 ms later), heard after 2310 ms (410 ms later)
        Queue it made: 312 items, from spotify
        Source: tidal, flac 96000 Hz 24 bit 2 ch
        Sent as: flac 48000 Hz 24 bit 2 ch, rated LOSSLESS, bit-perfect false
        Badge: LOSSLESS, though the source is rated HI_RES: resampled 96000 to 48000, normalization
        Changes on the way: resampled 96000 to 48000, normalization
        Normalization: measurement_only, gain -3.5 dB
        Crossfade: disabled

        ## This device as a speaker
        Used: yes
        State: Ready
        Listed by the server: yes
        Asks for: FLAC 24 bit
        Decodes: nothing now
        Output: BLUETOOTH, 48000 Hz, 16 bit
        Stream format: lossless
        Match output: yes
        Above 48 kHz over USB: not allowed
        Volume in the app: 80
        Volume of the device: 100
        Last stop: Starved, 3 min ago
        Underruns: 2

        ## Speakers
        3 known to the server, 2 available, 1 hidden
        speaker#1: sonos player, playing, selected, played to by airplay, leads speaker#2
        speaker#2: airplay player, unknown, unavailable, plays along with speaker#1
        speaker#3: this device sendspin player, idle, hidden

        ## Music providers
        spotify x2
        tidal x1

        ## Last crash
        When: 2 days ago
        In: 0.1.0
        java.lang.IllegalStateException
          at com.skullpluggery.casaamp.core.X.y:12
        The log before it:
        -0:01.0 Playing: speaker#1 plays item#1

        ## Recent log
        -1:03.4 Test: no answer from <server>
        -1:03.4 Test: signed in as <server>
        -1:03.4 Test: token <removed>
        -1:03.4 Test: speaker#1 plays item#2
        -1:03.4 Test: speaker#2 left
        -1:03.4 Test: this device on port <removed>
        -1:03.4 Test: write to <server>
        -1:03.4 Test: <server> is <server>
        -1:03.4 Test: <account> asked
        -1:03.4 Test: speaker#1, playing, item#1
        """.trimIndent(),
        textOf(report().sections(includeTitles = false)),
    )

    @Test
    fun anAddressWithoutEncryptionSaysWhy() {
        val at = { url: String, place: AddressPlace? -> report(SessionState.Connecting(url, "wren.calloway", server, localNetworkWanted = true), place).sections(false).first { it.heading == "Server" }.rows.associate { it.label to it.value } }
        assertEquals("http, an IP address, the local network", at("http://192.168.7.9:8095", null)["Address"])
        assertEquals("no: the address in use is http", at("http://192.168.7.9:8095", null)["Encrypted"])
        assertEquals("no: the address in use is http, though the VPN encrypts what goes through it", at("http://100.64.0.9:8095", null)["Encrypted"])
        assertEquals("http, a name that was not looked up or not found", at("http://musicbox", null)["Address"])
        assertEquals("not connected, the local network is not allowed", at("http://musicbox", null)["Connection"])
    }

    @Test
    fun aCertificateThatIsNotTrustedIsToldWithoutTheServersName() {
        val report = report(SessionState.Connecting("https://music.example.com", "wren.calloway", server, certificateUntrusted = true))
        val text = textOf(report.sections(false))
        assertEquals("not connected, the server's certificate is not trusted", report.sections(false).first { it.heading == "Server" }.rows.first { it.label == "Connection" }.value)
        assertFalse("music.example.com" in text)
    }

    @Test
    fun signedOutItStillTellsWhatItCan() {
        val text = textOf(report(SessionState.SignedOut()).sections(includeTitles = false))
        assertTrue("Connection: signed out" in text && "Encrypted: no address" in text)
        assertFalse("## Titles" in text)
    }

    private fun DiagnosticsReport.rows(section: String) = sections(false).first { it.heading == section }.rows.associate { it.label to it.value }

    @Test
    fun aFailedSignInIsToldWithoutASession() {
        val typed = "https://nas.wren-home.example:8443"
        val failure = ConnectionFailure(ConnectionTrouble.TLS, error = "SSLHandshakeException")
        val report = report(
            SessionState.SignedOut(),
            AddressPlace.INTERNET,
            vpn = false,
            AddressCheck(typed, NOW - 5_000, null, failure),
            SignInAttempt(SignInMethod.PASSWORD, typed, NOW - 9_000).failed(failure).ended(SignInResult.Failed(SignInError.UNREACHABLE)),
        )
        val server = report.rows("Server")
        assertEquals(
            listOf("unknown", "https, a name that leads to the internet", "yes", "no VPN is active", "failed, TLS, SSLHandshakeException, 5 s ago", "signed out"),
            listOf("Music Assistant", "Address", "Encrypted", "Through the VPN", "Address check", "Connection").map(server::get),
        )
        assertEquals("by password, 9 s ago: failed, at the encrypted connection, UNREACHABLE, TLS, SSLHandshakeException", report.rows("Sign-in")["Last try"])
        val told = textOf(report.sections(false)) + problemPageOf(report.facts, null).url
        /* The name of a server that nobody is connected to is known to no one, the app included. */
        assertEquals(emptyList(), (secrets - "Quillfield House" + "wren-home" + "nas.").filter { told.contains(it, ignoreCase = true) })
    }

    @Test
    fun aServerThatAnsweredIsToldBeforeAnyoneSignsIn() {
        val rows = report(SessionState.SignedOut(), check = AddressCheck("http://100.64.0.9:8095", NOW, server.copy(serverVersion = "2.9.1", schemaVersion = 40), null), vpn = false).rows("Server")
        assertEquals("2.9.1, schema 40", rows["Music Assistant"])
        assertEquals("a server answered that is too old, 0 s ago", rows["Address check"])
        assertEquals("its address is in a VPN's own network, but no VPN is active", rows["Through the VPN"])
    }

    @Test
    fun timesAreToldBackFromNow() = assertEquals(listOf("-0:00.0", "-0:12.3", "-59:59.9", "-1:02:03.0"), listOf(5_000_000L, 4_987_700L, 1_400_100L, 1_277_000L).map { before(it, 5_000_000) })
}
