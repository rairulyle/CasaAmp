package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import com.skullpluggery.casaamp.core.diagnostics.RoundTrip
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel.Facts
import com.skullpluggery.casaamp.ui.common.EnglishStrings
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class DiagnosticsTextTest {
    private val server = ServerInfo(serverId = "test", serverVersion = "2.10.16", schemaVersion = 65, name = "Living Room Server")
    private val facts = Facts(
        session = SessionState.Ready(server, username = "listener", seq = 1, baseUrl = "https://music.example.com"),
        roundTrip = RoundTrip(latestMs = 12, minMs = 8, medianMs = 11, maxMs = 40),
        useAsSpeaker = true,
        output = OutputFormat(48_000, 16, fromDevice = true, device = OutputDevice("Zoë's Soundbar", OutputRoute.BLUETOOTH, 96_000, 24)),
    )

    private fun sections(facts: Facts = this.facts, isRelease: Boolean = true, wide: Boolean = true) = diagnosticsOf(
        AppBuild("0.1.0", 7, isRelease),
        DeviceFacts("Box 4K", androidVersion = "14", sdk = 34, wide = wide),
        facts,
        EnglishStrings,
    )

    private fun List<DiagnosticsSection>.value(label: String) = flatMap { it.rows }.single { it.label == label }.value

    /* The whole text is compared, so nothing private can be added to it unnoticed: no address, no name of the server,
       the user or the audio device. */
    @Test
    fun theReportHoldsThePageAndNothingPrivate() {
        val ring = LogRing { 3_661_000 }
        ring.add("Speaker", "connected")
        ring.add("Session", "no answer from https://music.example.com for listener@music.example.com")
        assertEquals(
            """
            App
            Version: 0.1.0
            Build number: 7
            Build type: Release

            Server
            Music Assistant: 2.10.16
            Schema: 65
            Encrypted: Yes
            Client certificate: No
            Connection: Connected
            Round trip: 12 ms (min 8, median 11, max 40)

            This device
            Model: Box 4K
            Android: 14 (API 34)
            Layout: Wide
            Local network access: Not needed on this Android version
            Acts as a speaker: Yes
            Audio output: Bluetooth · 48${'\u00A0'}kHz · 16-bit

            Recent log
            01:01:01 Speaker: connected
            01:01:01 Session: no answer from <server> for <server>
            """.trimIndent(),
            reportText(sections(), ring.lines.value, EnglishStrings, ZoneOffset.UTC),
        )
    }

    @Test
    fun localNetworkAccessSaysWhetherItIsGranted() = assertEquals(
        listOf("Granted", "Not granted"),
        listOf(LocalNetworkAccess.GRANTED, LocalNetworkAccess.MISSING).map { sections(facts.copy(localNetwork = it)).value("Local network access") },
    )

    @Test
    fun aClientCertificateIsOnlySaidToBeThere() =
        assertEquals("Yes", sections(facts.copy(clientCertificate = true)).value("Client certificate"))

    @Test
    fun whatIsNotKnownSaysSo() {
        val connecting = SessionState.Connecting("http://192.0.2.7:8095", "listener")
        val shown = sections(Facts(connecting, roundTrip = null, useAsSpeaker = false, output = null), isRelease = false, wide = false)
        assertEquals(
            listOf("Dev", "Unknown", "Unknown", "No", "Not connected", "Unknown", "Narrow", "No", "Unknown"),
            listOf("Build type", "Music Assistant", "Schema", "Encrypted", "Connection", "Round trip", "Layout", "Acts as a speaker", "Audio output").map { shown.value(it) },
        )
    }

    @Test
    fun anEmptyLogHasNoHeading() =
        assertEquals("Audio output: Bluetooth · 48\u00A0kHz · 16-bit", reportText(sections(), emptyList(), EnglishStrings).lines().last())
}
