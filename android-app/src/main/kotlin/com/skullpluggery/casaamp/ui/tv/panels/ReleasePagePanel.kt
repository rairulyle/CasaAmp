package com.skullpluggery.casaamp.ui.tv.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.diagnostics.ProblemPage
import com.skullpluggery.casaamp.core.update.AppRelease
import com.skullpluggery.casaamp.core.update.ReleaseSite
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.update.thisBuild

/* `address` is what to type where the code cannot be scanned. */
internal data class ReleasePage(@StringRes val title: Int, val version: String, val url: String, val address: String = url.removePrefix("https://"))

internal val installedPage = ReleasePage(
    title = R.string.release_whats_new,
    version = thisBuild.identity,
    url = ReleaseSite.github.pageOfInstalled(thisBuild),
)

internal fun problemPage(url: String) = ReleasePage(R.string.settings_report_problem, thisBuild.identity, url, ProblemPage.ADDRESS)

internal fun pageOf(release: AppRelease) = ReleasePage(R.string.release_title, release.version, release.page)

/* The page as a code to scan, on a device that cannot open it itself. */
@Composable
internal fun ReleasePagePanel(visible: Boolean, page: ReleasePage, onClose: () -> Unit) {
    SidePanel(
        visible = visible,
        title = stringResource(page.title),
        subtitle = stringResource(R.string.settings_summary_version, page.version),
        onClose = onClose,
    ) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.tryRequestFocus() }
        Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            PanelMessage(text = stringResource(R.string.release_scan), focus = focus)
            PanelQrCode(url = page.url, description = stringResource(R.string.release_code))
            Text(
                text = page.address,
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.padding(horizontal = PanelIndent, vertical = CasaSpace.medium),
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ReleasePagePanelPreview() {
    CasaAmpTheme { ReleasePagePanel(visible = true, page = installedPage, onClose = {}) }
}
