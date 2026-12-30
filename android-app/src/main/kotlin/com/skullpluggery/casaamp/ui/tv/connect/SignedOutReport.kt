package com.skullpluggery.casaamp.ui.tv.connect

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.DiagnosticsViewModel
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.TextLink
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.panels.ReleasePage
import com.skullpluggery.casaamp.ui.tv.panels.ReleasePagePanel
import com.skullpluggery.casaamp.ui.tv.panels.problemPage
import com.skullpluggery.casaamp.ui.tv.settings.ReportProblemRoute
import com.skullpluggery.casaamp.update.openPage

/* Whoever cannot sign in never sees Settings. On a television the link stands in the corner that no form reaches; elsewhere it has
   a strip of its own under the screen, which scrolls, and gives it up to the keyboard. */
@Composable
internal fun WithProblemLink(onReport: () -> Unit, screen: @Composable () -> Unit) {
    val layout = LocalWindowLayout.current
    val link = @Composable { modifier: Modifier -> TextLink(text = stringResource(R.string.settings_report_problem), style = CasaType.caption, onClick = onReport, modifier = modifier) }
    if (layout.television) {
        Box(modifier = Modifier.fillMaxSize()) {
            screen()
            link(Modifier.align(Alignment.BottomEnd).padding(end = layout.edges.end, bottom = layout.edges.bottom))
        }
        return
    }
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.weight(1f)) { screen() }
        if (!typing) link(Modifier.padding(bottom = layout.edges.bottom).heightIn(min = TouchTarget))
    }
}

/** The page of Settings, for whoever is signed out. */
@Composable
internal fun SignedOutReport(viewModel: DiagnosticsViewModel, onClose: () -> Unit) {
    val layout = LocalWindowLayout.current
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    var page by remember { mutableStateOf<ReleasePage?>(null) }
    var codeShown by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    InitialFocusEffect { focus.tryRequestFocus() }
    DisposableEffect(viewModel) { onDispose(viewModel::forget) }
    Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
        Box(modifier = Modifier.padding(start = layout.edges.start, end = layout.edges.end, top = layout.edges.top).focusRequester(focus).focusGroup()) {
            ReportProblemRoute(viewModel) { url ->
                if (layout.television || !context.openPage(url)) {
                    page = problemPage(url)
                    codeShown = true
                }
            }
        }
        page?.let {
            ReleasePagePanel(visible = codeShown, page = it, onClose = {
                codeShown = false
                focus.tryRequestFocus()
            })
        }
    }
}
