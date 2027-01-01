package com.skullpluggery.casaamp.ui.tv.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.diagnostics.ProblemPage
import com.skullpluggery.casaamp.core.diagnostics.ReportRow
import com.skullpluggery.casaamp.core.diagnostics.ReportSection
import com.skullpluggery.casaamp.core.diagnostics.problemPageOf
import com.skullpluggery.casaamp.core.diagnostics.textOf
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.diagnostics.WindowFacts
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.read

private const val LABEL_SHARE = 0.4f
private const val VALUE_SHARE = 0.6f

@Composable
fun DiagnosticsRoute(viewModel: DiagnosticsViewModel, onReport: () -> Unit) {
    val sections = rememberSections(viewModel)
    val context = LocalContext.current
    val television = LocalWindowLayout.current.television
    val moves = LocalEffects.current.motion
    var copied by remember { mutableStateOf(false) }
    ReadingPage(title = stringResource(R.string.settings_diagnostics), spacing = CasaSpace.small, loaded = sections.isNotEmpty(), action = { modifier ->
        Actions(modifier) {
            /* Nothing on a television would take the text. */
            if (!television) {
                Action(AppIcons.Copy, stringResource(if (copied) R.string.diagnostics_copied else R.string.diagnostics_copy), changes = true) {
                    context.copyReport(textOf(sections))
                    viewModel.left()
                    copied = true
                }
                Action(AppIcons.Share, stringResource(R.string.diagnostics_share)) {
                    context.shareReport(textOf(sections))
                    viewModel.left()
                }
            }
            Action(AppIcons.ReportProblem, stringResource(R.string.settings_report_problem), onClick = onReport)
        }
    }) { report(sections, moves) }
}

/** What will happen and what goes along, before anything leaves the app. `openPage` shows a code to scan where no browser is. */
@Composable
fun ReportProblemRoute(viewModel: DiagnosticsViewModel, openPage: (url: String) -> Unit) {
    val sections = rememberSections(viewModel)
    val report by viewModel.report.collectAsStateWithLifecycle()
    val titles by viewModel.includeTitles.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val television = LocalWindowLayout.current.television
    ReportProblemScreen(sections, titles, viewModel::toggleTitles) {
        val taken = report ?: return@ReportProblemScreen
        val text = textOf(sections)
        val page = problemPageOf(taken.facts, text.takeUnless { television })
        if (!television) {
            context.copyReport(text)
            viewModel.left()
        }
        openPage(page.url)
    }
}

@Composable
private fun ReportProblemScreen(sections: List<ReportSection>, titles: Boolean, onToggleTitles: () -> Unit, onContinue: () -> Unit) {
    val television = LocalWindowLayout.current.television
    val moves = LocalEffects.current.motion
    val state = stringResource(if (titles) R.string.settings_on else R.string.settings_off)
    ReadingPage(title = stringResource(R.string.settings_report_problem), spacing = CasaSpace.small, loaded = sections.isNotEmpty(), action = { modifier ->
        Actions(modifier) {
            Action(AppIcons.OpenLink, stringResource(R.string.report_continue), onClick = onContinue)
            Action(
                icon = if (titles) AppIcons.Checked else AppIcons.Unchecked,
                text = stringResource(R.string.report_include_titles),
                onClick = onToggleTitles,
                modifier = Modifier.semantics {
                    role = Role.Switch
                    stateDescription = state
                },
            )
        }
    }) {
        item(key = "what happens") {
            Text(
                text = if (television) stringResource(R.string.report_what_happens_scan, ProblemPage.ADDRESS) else stringResource(R.string.report_what_happens),
                style = CasaType.caption,
                color = CasaTheme.colors.text,
                modifier = Modifier.widthIn(max = readingMaxWidth),
            )
        }
        item(key = "private") {
            Text(
                text = stringResource(R.string.report_private),
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.widthIn(max = readingMaxWidth).padding(bottom = CasaSpace.medium),
            )
        }
        report(sections, moves)
    }
}

@Composable
private fun rememberSections(viewModel: DiagnosticsViewModel): List<ReportSection> {
    val window = windowFacts()
    val frame = LocalFrame.current
    val layout = LocalWindowLayout.current
    val activity = LocalActivity.current
    val touch = byTouch()
    LaunchedEffect(viewModel) { viewModel.open(window.copy(screen = frame.read(activity, layout, touch))) }
    val report by viewModel.report.collectAsStateWithLifecycle()
    val titles by viewModel.includeTitles.collectAsStateWithLifecycle()
    return remember(report, titles) { report?.sections(titles).orEmpty() }
}

@Composable
private fun windowFacts(): WindowFacts {
    val layout = LocalWindowLayout.current
    val context = LocalContext.current
    return windowFactsOf(layout, language = LocalConfiguration.current.locales[0].toLanguageTag())
}

internal fun windowFactsOf(layout: WindowLayout, language: String): WindowFacts {
    val size = when {
        layout.television -> null
        layout.compact -> "narrow window"
        else -> "wide window"
    }
    return WindowFacts(
        form = listOfNotNull(if (layout.television) "television" else "touch", size).joinToString(", "),
        rows = listOf(
            ReportRow("Window", "${layout.width.value.toInt()} x ${layout.height.value.toInt()} dp"),
            ReportRow("Language", language),
            ReportRow("Font scale", layout.fontScale.toString()),
        ),
    )
}

private fun Context.copyReport(report: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.diagnostics_report_subject), report))

private fun Context.shareReport(report: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, getString(R.string.diagnostics_report_subject))
        .putExtra(Intent.EXTRA_TEXT, report)
    startActivity(Intent.createChooser(send, null))
}

@Composable
private fun Actions(modifier: Modifier, actions: @Composable () -> Unit) = FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
    verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
) { actions() }

@Composable
private fun Action(icon: AppIcon, text: String, modifier: Modifier = Modifier, changes: Boolean = false, onClick: () -> Unit) =
    CasaPill(text = text, onClick = onClick, icon = icon, modifier = modifier.heightIn(min = TouchTarget), changes = changes)

/* As it is copied, in English wherever the app speaks another language: it is for whoever reads the report. */
private fun LazyListScope.report(sections: List<ReportSection>, moves: Boolean) = sections.forEachIndexed { index, section ->
    item(key = section.heading) { SectionHeading(section.heading, first = index == 0, modifier = comes(moves)) }
    items(section.rows, key = { "${section.heading} ${it.label}" }) { FactRow(it, comes(moves)) }
    itemsIndexed(section.lines, key = { line, _ -> "${section.heading} $line" }) { _, line ->
        Text(text = line, style = CasaType.small, color = CasaTheme.colors.textSecondary, modifier = comes(moves).widthIn(max = readingMaxWidth))
    }
}

private fun LazyItemScope.comes(moves: Boolean): Modifier =
    if (moves) Modifier.animateItem(CasaMotion.pageFades, CasaMotion.pageSlides, CasaMotion.pageFades) else Modifier.animateItem(CasaMotion.pageOnlyComes, null, null)

@Composable
private fun SectionHeading(text: String, first: Boolean, modifier: Modifier) {
    Text(
        text = text,
        style = CasaType.caption,
        color = CasaTheme.colors.text,
        modifier = modifier.padding(top = if (first) 0.dp else CasaSpace.medium).semantics { heading() },
    )
}

@Composable
private fun FactRow(row: ReportRow, modifier: Modifier) {
    Row(
        modifier = modifier.widthIn(max = readingMaxWidth).fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        Text(text = row.label, style = CasaType.small, color = CasaTheme.colors.textSecondary, modifier = Modifier.weight(LABEL_SHARE))
        Text(text = row.value, style = CasaType.small, color = CasaTheme.colors.text, modifier = Modifier.weight(VALUE_SHARE))
    }
}

private val previewSections = listOf(
    ReportSection("Build", listOf(ReportRow("CasaAmp", "0.1.0 · dev · f39db582"), ReportRow("Build number", "1"))),
    ReportSection("Recent log", lines = listOf("-0:12.3 Connection: connected, server 2.11.1, schema 140", "-0:11.9 Playing: speaker#1, playing, item#1")),
)

@Composable
private fun ReportProblemPreview() = CasaThemePreview(Themes.dynamic) {
    CasaAmpTheme {
        Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            ReportProblemScreen(previewSections, titles = false, onToggleTitles = {}, onContinue = {})
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ReportProblemRemotePreview() = ReportProblemPreview()

@Preview(device = "id:pixel_8")
@Composable
private fun ReportProblemTouchPreview() = ReportProblemPreview()
