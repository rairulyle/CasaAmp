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
import com.skullpluggery.casaamp.BuildConfig
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.update.AppRelease
import com.skullpluggery.casaamp.core.update.ReleaseSite
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

internal data class ReleasePage(@StringRes val title: Int, val version: String, val url: String)

internal val installedPage = ReleasePage(
    title = R.string.release_whats_new,
    version = BuildConfig.VERSION_NAME,
    url = ReleaseSite.github.pageOfInstalled(BuildConfig.VERSION_NAME, isRelease = BuildConfig.BUILD_TYPE == "release"),
)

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
                text = page.url.removePrefix("https://"),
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
