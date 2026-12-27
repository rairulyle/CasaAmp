package com.skullpluggery.casaamp.ui.tv.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.signin.DeviceSignIn
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.QrCode
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

val otherDeviceWidth = 240.dp
private val qrSize = 200.dp

/** The block beside the sign-in fields. Between two codes it holds its place with only the title. */
@Composable
fun OtherDeviceSignIn(state: DeviceSignIn.State, signingIn: Boolean, onNewCode: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.width(otherDeviceWidth), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = stringResource(R.string.other_device_title), style = CasaType.body, color = CasaTheme.colors.text)
        when (state) {
            is DeviceSignIn.State.Waiting -> Code(state.url)
            DeviceSignIn.State.Received, DeviceSignIn.State.Off -> if (state == DeviceSignIn.State.Received || signingIn) Text(
                text = stringResource(R.string.connect_signing_in),
                style = CasaType.caption,
                color = CasaTheme.colors.textSecondary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            DeviceSignIn.State.Expired -> {
                Text(text = stringResource(R.string.other_device_expired), style = CasaType.caption, color = CasaTheme.colors.textSecondary)
                CasaSurface(
                    onClick = onNewCode,
                    shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
                    colors = CasaFocus.colors(),
                    border = CasaFocus.border(CasaTheme.shapes.pill),
                    scale = CasaFocus.scale,
                ) {
                    Text(
                        text = stringResource(R.string.other_device_new_code),
                        style = CasaType.body,
                        modifier = Modifier.padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
                    )
                }
            }
            DeviceSignIn.State.Unavailable -> Unit
        }
    }
}

@Composable
private fun Code(url: String) {
    QrCode(text = url, dark = CasaTheme.colors.background, light = CasaTheme.colors.text, modifier = Modifier.size(qrSize).clip(CasaTheme.shapes.card))
    Text(text = url, style = CasaType.caption, color = CasaTheme.colors.textSecondary)
    Text(
        text = stringResource(R.string.other_device_waiting),
        style = CasaType.caption,
        color = CasaTheme.colors.textSecondary,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}
