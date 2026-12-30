package com.skullpluggery.casaamp.ui.tv.frame

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.network.LocalNetworkFix
import com.skullpluggery.casaamp.core.network.LocalNetworkPermission
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.network.LOCAL_NETWORK_PERMISSION
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.panels.PanelIndent
import com.skullpluggery.casaamp.ui.tv.panels.SidePanel

/** Lets the user allow the local network: with the explanation, or in the system's settings where only those still help. */
val LocalNetworkFixer = staticCompositionLocalOf<() -> Unit> { {} }

private fun Context.openAppSettings() {
    val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    try {
        startActivity(page)
        Toast.makeText(this, R.string.local_network_in_settings, Toast.LENGTH_LONG).show()
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

/* Around the whole app: the explanation lies over whatever needed the local network, and then the system asks. */
@Composable
fun AsksForLocalNetwork(permission: LocalNetworkPermission, content: @Composable () -> Unit) {
    val state by permission.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission.answered() }
    val fix = remember(permission, context) { { if (permission.fix() == LocalNetworkFix.SETTINGS) context.openAppSettings() } }
    val behind = remember { FocusRequester() }
    val touch = byTouch()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permission.refresh() }
    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().focusRequester(behind)) {
            CompositionLocalProvider(LocalNetworkFixer provides fix, content = content)
        }
        LaunchedEffect(state.explaining) {
            if (touch) return@LaunchedEffect
            if (state.explaining) behind.saveFocusedChild() else behind.restoreFocusedChild()
        }
        LocalNetworkPanel(
            visible = state.explaining,
            onContinue = {
                permission.asked()
                question.launch(LOCAL_NETWORK_PERMISSION)
            },
            onClose = permission::putAway,
        )
    }
}

@Composable
private fun LocalNetworkPanel(visible: Boolean, onContinue: () -> Unit, onClose: () -> Unit) {
    SidePanel(visible = visible, title = stringResource(R.string.local_network_title), onClose = onClose) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.tryRequestFocus() }
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = PanelIndent, vertical = CasaSpace.small),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
        ) {
            Text(text = stringResource(R.string.local_network_reason), style = CasaType.body, color = CasaTheme.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
                CasaPill(text = stringResource(R.string.local_network_continue), onClick = onContinue, modifier = Modifier.focusRequester(first))
                CasaPill(text = stringResource(R.string.local_network_not_now), onClick = onClose)
            }
        }
    }
}

@Composable
private fun LocalNetworkPreview() = CasaThemePreview(Themes.dynamic) {
    CasaAmpTheme { LocalNetworkPanel(visible = true, onContinue = {}, onClose = {}) }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun LocalNetworkRemotePreview() = LocalNetworkPreview()

@Preview(device = "id:pixel_8")
@Composable
private fun LocalNetworkTouchPreview() = LocalNetworkPreview()
