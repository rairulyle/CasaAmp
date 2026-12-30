package com.skullpluggery.casaamp.ui.tv.settings

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.diagnostics.LogLine
import com.skullpluggery.casaamp.core.diagnostics.RoundTrip
import com.skullpluggery.casaamp.core.network.LocalNetworkAccess
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.baseUrl
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel.Facts
import com.skullpluggery.casaamp.ui.common.Strings
import com.skullpluggery.casaamp.ui.common.outputLine
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class AppBuild(val version: String, val number: Int, val isRelease: Boolean)

internal data class DeviceFacts(val model: String, val androidVersion: String, val sdk: Int, val wide: Boolean)

internal data class DiagnosticsRow(val label: String, val value: String)

internal data class DiagnosticsSection(val heading: String, val rows: List<DiagnosticsRow>)

private val logTime = DateTimeFormatter.ofPattern("HH:mm:ss")

/* It can leave the device: never the server's address or name, a username, a certificate's name, or what a speaker or audio device is called. */
internal fun diagnosticsOf(app: AppBuild, device: DeviceFacts, facts: Facts, s: Strings): List<DiagnosticsSection> {
    val unknown = s.get(R.string.diagnostics_unknown)
    val yesOrNo = { yes: Boolean -> s.get(if (yes) R.string.diagnostics_yes else R.string.diagnostics_no) }
    val row = { label: Int, value: String -> DiagnosticsRow(s.get(label), value) }
    val server = facts.session.server
    return listOf(
        DiagnosticsSection(
            s.get(R.string.diagnostics_app),
            listOf(
                row(R.string.settings_version, app.version),
                row(R.string.diagnostics_build, app.number.toString()),
                row(R.string.diagnostics_build_type, s.get(if (app.isRelease) R.string.diagnostics_build_release else R.string.diagnostics_build_dev)),
            ),
        ),
        DiagnosticsSection(
            s.get(R.string.settings_server),
            listOf(
                row(R.string.diagnostics_server_version, server?.serverVersion ?: unknown),
                row(R.string.diagnostics_schema, server?.schemaVersion?.toString() ?: unknown),
                row(R.string.diagnostics_encrypted, ServerAddress.parse(facts.session.baseUrl)?.isSecure?.let(yesOrNo) ?: unknown),
                row(R.string.settings_client_certificate, yesOrNo(facts.clientCertificate)),
                row(R.string.audio_fact_connection, s.get(connectionText(facts.session))),
                row(R.string.diagnostics_round_trip, facts.roundTrip?.let { roundTripText(it, s) } ?: unknown),
            ),
        ),
        DiagnosticsSection(
            s.get(R.string.settings_category_this_device),
            listOf(
                row(R.string.diagnostics_model, device.model),
                row(R.string.diagnostics_android, s.get(R.string.diagnostics_android_value, device.androidVersion, device.sdk)),
                row(R.string.diagnostics_layout, s.get(if (device.wide) R.string.diagnostics_layout_wide else R.string.diagnostics_layout_narrow)),
                row(R.string.local_network_title, s.get(accessText(facts.localNetwork))),
                row(R.string.diagnostics_speaker, yesOrNo(facts.useAsSpeaker)),
                row(R.string.diagnostics_audio_output, facts.output?.let { outputLine(it, s) } ?: unknown),
            ),
        ),
    )
}

private fun connectionText(session: SessionState): Int = when (session) {
    is SessionState.Ready -> R.string.diagnostics_connected
    is SessionState.Connecting -> R.string.diagnostics_not_connected
    is SessionState.SignedOut -> R.string.diagnostics_signed_out
}

private fun accessText(access: LocalNetworkAccess): Int = when (access) {
    LocalNetworkAccess.GRANTED -> R.string.diagnostics_granted
    LocalNetworkAccess.MISSING -> R.string.diagnostics_not_granted
    LocalNetworkAccess.NOT_NEEDED -> R.string.diagnostics_not_needed
}

private fun roundTripText(trip: RoundTrip, s: Strings) =
    s.get(R.string.diagnostics_round_trip_value, trip.latestMs, trip.minMs, trip.medianMs, trip.maxMs)

internal fun logText(line: LogLine, zone: ZoneId = ZoneId.systemDefault()): String =
    "${logTime.format(Instant.ofEpochMilli(line.timeMillis).atZone(zone))} ${line.tag}: ${line.message}"

internal fun reportText(sections: List<DiagnosticsSection>, log: List<LogLine>, s: Strings, zone: ZoneId = ZoneId.systemDefault()): String {
    val blocks = sections.map { section -> listOf(section.heading) + section.rows.map { "${it.label}: ${it.value}" } }
    val logged = log.map { logText(it, zone) }.takeIf { it.isNotEmpty() }?.let { listOf(s.get(R.string.diagnostics_log)) + it }
    return (blocks + listOfNotNull(logged)).joinToString("\n\n") { it.joinToString("\n") }
}
