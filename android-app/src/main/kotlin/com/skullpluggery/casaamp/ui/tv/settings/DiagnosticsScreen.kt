package com.skullpluggery.casaamp.ui.tv.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.diagnostics.LogLine
import com.skullpluggery.casaamp.core.diagnostics.RoundTrip
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

private const val LABEL_SHARE = 0.4f
private const val VALUE_SHARE = 0.6f

@Composable
fun DiagnosticsRoute(viewModel: DiagnosticsViewModel) {
    val facts by viewModel.facts.collectAsStateWithLifecycle()
    val log by viewModel.log.collectAsStateWithLifecycle()
    val strings = rememberStrings()
    val context = LocalContext.current
    val layout = LocalWindowLayout.current
    val sections = remember(facts, strings, layout.compact) { diagnosticsOf(thisBuild, thisDevice(wide = !layout.compact), facts, strings) }
    DiagnosticsScreen(
        sections = sections,
        log = log,
        onShare = { context.shareReport(reportText(sections, log, strings)) }.takeUnless { layout.television },
    )
}

private val thisBuild = AppBuild(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, isRelease = BuildConfig.BUILD_TYPE == "release")

private fun thisDevice(wide: Boolean) = DeviceFacts(Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT, wide)

private fun Context.shareReport(report: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.diagnostics_report_subject))
        .putExtra(Intent.EXTRA_TEXT, report)
    startActivity(Intent.createChooser(send, null))
}

@Composable
private fun DiagnosticsScreen(sections: List<DiagnosticsSection>, log: List<LogLine>, onShare: (() -> Unit)?) {
    ReadingPage(
        title = stringResource(R.string.settings_diagnostics),
        spacing = CasaSpace.small,
        action = onShare?.let { share ->
            { modifier ->
                SettingRowGroup(modifier = modifier) {
                    SettingRow(icon = Icons.Rounded.Share, label = stringResource(R.string.diagnostics_share), onClick = share)
                }
            }
        },
    ) {
        sections.forEachIndexed { index, section ->
            item(key = section.heading) { SectionHeading(section.heading, first = index == 0) }
            items(section.rows, key = { "${section.heading} ${it.label}" }) { FactRow(it) }
        }
        if (log.isNotEmpty()) {
            item(key = "log") { SectionHeading(stringResource(R.string.diagnostics_log)) }
            /* Keyed, so the lines being read stay in place while the oldest ones drop out above them. */
            items(log, key = { it.id }) { line ->
                Text(
                    text = remember(line) { logText(line) },
                    style = CasaType.caption,
                    color = CasaTheme.colors.textSecondary,
                    modifier = Modifier.widthIn(max = readingMaxWidth),
                )
            }
        }
    }
}

@Composable
private fun SectionHeading(text: String, first: Boolean = false) {
    Text(
        text = text,
        style = CasaType.body,
        color = CasaTheme.colors.text,
        modifier = Modifier.padding(top = if (first) 0.dp else CasaSpace.medium).semantics { heading() },
    )
}

@Composable
private fun FactRow(row: DiagnosticsRow) {
    Row(
        modifier = Modifier.widthIn(max = readingMaxWidth).fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        Text(text = row.label, style = CasaType.caption, color = CasaTheme.colors.textSecondary, modifier = Modifier.weight(LABEL_SHARE))
        Text(text = row.value, style = CasaType.caption, color = CasaTheme.colors.text, modifier = Modifier.weight(VALUE_SHARE))
    }
}

private val previewFacts = DiagnosticsViewModel.Facts(
    session = SessionState.Ready(
        ServerInfo(serverId = "preview", serverVersion = "2.10.16", schemaVersion = 65),
        username = "listener",
        seq = 1,
        baseUrl = "https://music.example.com",
    ),
    roundTrip = RoundTrip(latestMs = 12, minMs = 8, medianMs = 11, maxMs = 40),
    useAsSpeaker = true,
    output = OutputFormat(48_000, 16, fromDevice = true, device = OutputDevice(null, OutputRoute.HDMI, 192_000, 24)),
)

private val previewLog = listOf("service created", "status Connecting, wire SPEC_1_0_RC2", "connected")
    .mapIndexed { index, message -> LogLine(index.toLong(), index * 1_000L, "Speaker", message) }

@Composable
private fun DiagnosticsPreview(onShare: (() -> Unit)?) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                val device = DeviceFacts("Box", androidVersion = "14", sdk = 34, wide = true)
                DiagnosticsScreen(diagnosticsOf(AppBuild("0.1.0", 1, isRelease = false), device, previewFacts, rememberStrings()), previewLog, onShare)
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DiagnosticsRemotePreview() = DiagnosticsPreview(onShare = null)

@Preview(device = "id:pixel_8")
@Composable
private fun DiagnosticsTouchPreview() = DiagnosticsPreview(onShare = {})
