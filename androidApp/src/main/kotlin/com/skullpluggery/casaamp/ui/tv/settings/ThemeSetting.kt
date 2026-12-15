package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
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
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val iconSize = 24.dp

private val themeDescriptions = mapOf(
    Themes.glass.id to R.string.theme_glass_description,
    Themes.vinyl.id to R.string.theme_vinyl_description,
    Themes.materialYou.id to R.string.theme_material_you_description,
)

@StringRes
internal fun themeDescription(id: String): Int? = themeDescriptions[id]

/* The group's first focus callback, on attach, reports no focus: only a loss after focus was inside closes the list. */
internal fun closesOnFocusChange(hadFocus: Boolean, hasFocus: Boolean): Boolean = hadFocus && !hasFocus

@Composable
fun ThemeSetting(
    themes: List<ThemeSpec>,
    current: String,
    onChoose: (String) -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowFocus = remember { FocusRequester() }
    val choiceFocus = remember(themes) { themes.associate { it.id to FocusRequester() } }
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) choiceFocus[current]?.tryRequestFocus() }
    BackHandler(enabled = open) {
        rowFocus.tryRequestFocus()
        onOpenChange(false)
    }
    Column(
        modifier = modifier
            .background(if (open) CasaTheme.colors.fill else Color.Transparent, CasaTheme.shapes.card)
            .onFocusChanged {
                if (closesOnFocusChange(hadFocus, it.hasFocus)) onOpenChange(false)
                hadFocus = it.hasFocus
            }
            .focusGroup(),
    ) {
        ThemeRow(name = Themes.byId(current).name, open = open, onClick = { onOpenChange(!open) }, focus = rowFocus)
        if (open) {
            Column(modifier = Modifier.padding(CasaSpace.small), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                themes.forEach { theme ->
                    ThemeChoice(
                        theme = theme,
                        current = theme.id == current,
                        onClick = { onChoose(theme.id) },
                        focus = choiceFocus.getValue(theme.id),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeRow(name: String, open: Boolean, onClick: () -> Unit, focus: FocusRequester) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(ExpandableRowHeight).focusRequester(focus),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = if (open) Color.Transparent else CasaTheme.colors.fill),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = CasaSpace.large),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = stringResource(R.string.settings_theme), style = CasaType.body, modifier = Modifier.weight(1f))
            Text(text = name, style = CasaType.body, color = CasaTheme.colors.textSecondary, maxLines = 1)
            Icon(
                imageVector = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

@Composable
private fun ThemeChoice(theme: ThemeSpec, current: Boolean, onClick: () -> Unit, focus: FocusRequester) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CasaSpace.medium, vertical = CasaSpace.control),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = theme.name, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                themeDescription(theme.id)?.let {
                    Text(
                        text = stringResource(it),
                        style = CasaType.caption,
                        color = CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = if (current) stringResource(R.string.settings_theme_current) else null,
                tint = if (focused) CasaTheme.colors.text else CasaTheme.colors.accent,
                modifier = Modifier.size(iconSize).alpha(if (current) 1f else 0f),
            )
        }
    }
}

@Composable
private fun ThemeSettingPreview(spec: ThemeSpec, open: Boolean) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                ThemeSetting(
                    themes = Themes.all,
                    current = spec.id,
                    onChoose = {},
                    open = open,
                    onOpenChange = {},
                    modifier = Modifier.width(previewWidth),
                )
            }
        }
    }
}

private val previewWidth = 640.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemeSettingClosedPreview() = ThemeSettingPreview(Themes.glass, open = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemeSettingOpenGlassPreview() = ThemeSettingPreview(Themes.glass, open = true)

@Preview(device = "id:tv_1080p")
@Composable
private fun ThemeSettingOpenMaterialYouPreview() = ThemeSettingPreview(Themes.materialYou, open = true)
