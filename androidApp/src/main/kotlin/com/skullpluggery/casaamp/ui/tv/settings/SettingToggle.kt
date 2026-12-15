package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.ThemeSpec
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus

@Composable
fun SettingToggle(label: String, on: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier, help: String? = null) {
    val state = stringResource(if (on) R.string.settings_on else R.string.settings_off)
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = { onToggle(!on) },
        modifier = modifier
            .heightIn(min = ExpandableRowHeight)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                role = Role.Switch
                stateDescription = state
            },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = ExpandableRowHeight).padding(horizontal = CasaSpace.large, vertical = CasaSpace.control),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = CasaType.body)
                help?.let { Text(text = it, style = CasaType.caption, color = CasaTheme.colors.textSecondary) }
            }
            Text(
                text = state,
                style = CasaType.body,
                color = when {
                    focused -> CasaTheme.colors.text
                    on -> CasaTheme.colors.accent
                    else -> CasaTheme.colors.textSecondary
                },
            )
        }
    }
}

@Composable
private fun SettingTogglePreview(spec: ThemeSpec, on: Boolean) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                SettingToggle(
                    label = stringResource(R.string.settings_match_output),
                    help = stringResource(R.string.settings_match_output_help),
                    on = on,
                    onToggle = {},
                    modifier = Modifier.width(previewWidth).fillMaxWidth(),
                )
            }
        }
    }
}

private val previewWidth = 640.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleGlassOnPreview() = SettingTogglePreview(Themes.glass, on = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleGlassOffPreview() = SettingTogglePreview(Themes.glass, on = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleDynamicOnPreview() = SettingTogglePreview(Themes.dynamic, on = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleDynamicOffPreview() = SettingTogglePreview(Themes.dynamic, on = false)
