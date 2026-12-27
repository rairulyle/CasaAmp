package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.closesOnFocusChange
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val rowIconSize = 24.dp

/** A line under a row: what it is doing in the secondary colour, or why something failed in the error colour. */
class RowNote(val text: String, val isError: Boolean = false)

@Composable
fun SettingsHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CasaType.caption,
        color = CasaTheme.colors.textSecondary,
        modifier = modifier.padding(horizontal = CasaSpace.medium).semantics { heading() },
    )
}

/* Rows that belong together, on one surface. The rows draw none of their own until they have focus. */
@Composable
fun SettingRowGroup(modifier: Modifier = Modifier, rows: @Composable ColumnScope.() -> Unit) {
    Column(modifier = modifier.background(CasaTheme.colors.fill, CasaTheme.shapes.card), content = rows)
}

@Composable
fun SettingDivider() {
    Box(modifier = Modifier.padding(horizontal = CasaSpace.medium).fillMaxWidth().height(CasaSpace.hairline).background(CasaTheme.colors.outline))
}

@Composable
fun SettingRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    note: RowNote? = null,
    end: @Composable () -> Unit = {},
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = ExpandableRowHeight),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = ExpandableRowHeight).padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = CasaType.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                detail?.let {
                    Text(
                        text = it,
                        style = CasaType.caption,
                        color = CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                note?.let { Note(it) }
            }
            end()
        }
    }
}

@Composable
fun SettingIcon(icon: ImageVector) {
    Icon(imageVector = icon, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(rowIconSize))
}

@Composable
fun OpensInPlace(open: Boolean) = SettingIcon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore)

@Composable
fun OpensScreen() = SettingIcon(Icons.AutoMirrored.Rounded.KeyboardArrowRight)

@Composable
private fun Note(note: RowNote) {
    Text(
        text = note.text,
        style = CasaType.caption,
        color = if (note.isError) CasaTheme.colors.error else CasaTheme.colors.textSecondary,
    )
}

/* OK opens a field under the row with the value in it, and OK again opens the keyboard, as on the Connect
   screen. The keyboard's Done confirms; Back, or focus leaving the row and its field, leaves the value as it
   was. `onConfirm` says whether the field closes: if not, it stays open with the text and `refused`, `note`
   or `help` under it, and it closes once `value` changes. `field` replaces the plain text field, given
   the text, its focus and the confirm action.
   Focus moves between the row and the field while both are shown, so it is never dropped. */
@Composable
fun SettingEditRow(
    icon: ImageVector,
    label: String,
    value: String,
    onConfirm: (String) -> Boolean,
    modifier: Modifier = Modifier,
    note: RowNote? = null,
    help: String? = null,
    refused: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onOpen: () -> Unit = {},
    field: (@Composable (text: TextFieldState, focus: FocusRequester, confirm: () -> Unit) -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }
    var wasRefused by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    var openedWith by remember { mutableStateOf(value) }
    val rowFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val text = remember { TextFieldState() }
    val close = { keepFocus: Boolean ->
        if (keepFocus) rowFocus.tryRequestFocus()
        editing = false
        wasRefused = false
    }
    LaunchedEffect(editing) { if (editing) fieldFocus.tryRequestFocus() }
    LaunchedEffect(value) { if (editing && value != openedWith) close(true) }
    BackHandler(enabled = editing) { close(true) }
    Column(
        modifier = modifier
            .onFocusChanged {
                if (editing && closesOnFocusChange(hadFocus, it.hasFocus)) close(false)
                hadFocus = it.hasFocus
            }
            .focusGroup(),
    ) {
        SettingRow(
            icon = icon,
            label = label,
            detail = value,
            note = note.takeUnless { editing },
            onClick = {
                if (!editing) {
                    text.setTextAndPlaceCursorAtEnd(value)
                    openedWith = value
                    onOpen()
                }
                editing = !editing
            },
            modifier = Modifier.focusRequester(rowFocus),
            end = { OpensInPlace(open = editing) },
        )
        if (editing) {
            Column(
                modifier = Modifier.padding(CasaSpace.small),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
            ) {
                val confirm = { if (onConfirm(text.text.toString())) close(true) else wasRefused = true }
                if (field != null) {
                    field(text, fieldFocus, confirm)
                } else {
                    CasaTextField(state = text, focusRequester = fieldFocus, keyboardType = keyboardType, onImeAction = confirm)
                }
                val shown = refused?.takeIf { wasRefused }?.let { RowNote(it, isError = true) } ?: note ?: help?.let { RowNote(it) }
                shown?.let { Box(modifier = Modifier.padding(horizontal = CasaSpace.medium)) { Note(it) } }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingRowsPreview() {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(
                modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
            ) {
                SettingRowGroup(modifier = Modifier.width(previewWidth)) {
                    SettingRow(icon = Setting.Server.icon, label = stringResource(R.string.settings_server), detail = "Living Room Server · 2.10.16", onClick = {})
                    SettingDivider()
                    SettingEditRow(
                        icon = Setting.ServerAddress.icon,
                        label = stringResource(R.string.settings_server_address),
                        value = "https://music.example.com",
                        onConfirm = { true },
                        note = RowNote(stringResource(R.string.error_unreachable), isError = true),
                    )
                    SettingDivider()
                    SettingRow(
                        icon = Setting.Licences.icon,
                        label = stringResource(R.string.settings_licences),
                        onClick = {},
                        end = { OpensScreen() },
                    )
                }
            }
        }
    }
}

private val previewWidth = 536.dp
