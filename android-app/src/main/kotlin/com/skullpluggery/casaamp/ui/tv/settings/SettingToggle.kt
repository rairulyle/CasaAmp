package com.skullpluggery.casaamp.ui.tv.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

private val switchWidth = 52.dp
private val switchHeight = 28.dp
private val thumbInset = 5.dp

@Composable
fun SettingToggle(icon: AppIcon, label: String, help: String, on: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val state = stringResource(if (on) R.string.settings_on else R.string.settings_off)
    SettingRow(
        icon = icon,
        label = label,
        detail = help,
        detailInFull = true,
        onClick = { onToggle(!on) },
        modifier = modifier.semantics {
            role = Role.Switch
            stateDescription = state
        },
        end = { SettingSwitch(on) },
    )
}

@Composable
fun SettingSwitch(on: Boolean) {
    val colors = CasaTheme.colors
    val place by animateFloatAsState(if (on) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.switchMoves else snap(), label = "switch")
    Canvas(modifier = Modifier.size(switchWidth, switchHeight)) {
        val end = size.height / 2
        val edge = CasaSpace.hairline.toPx() * 2
        drawRoundRect(color = lerp(colors.track, colors.accent, place), cornerRadius = CornerRadius(end))
        drawRoundRect(
            color = lerp(colors.textSecondary, colors.accent, place),
            topLeft = Offset(edge / 2, edge / 2),
            size = Size(size.width - edge, size.height - edge),
            cornerRadius = CornerRadius(end - edge / 2),
            style = Stroke(edge),
        )
        drawCircle(
            color = lerp(colors.textSecondary, colors.background, place),
            radius = end - thumbInset.toPx(),
            center = Offset(lerp(end, size.width - end, place), end),
        )
    }
}

@Composable
private fun SettingTogglePreview(on: Boolean) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                SettingRowGroup(modifier = Modifier.width(previewWidth)) {
                    SettingToggle(
                        icon = Setting.MatchOutput.icon,
                        label = stringResource(R.string.settings_match_output),
                        help = stringResource(R.string.settings_match_output_help),
                        on = on,
                        onToggle = {},
                    )
                }
            }
        }
    }
}

private val previewWidth = 536.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleOnPreview() = SettingTogglePreview(on = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingToggleOffPreview() = SettingTogglePreview(on = false)
