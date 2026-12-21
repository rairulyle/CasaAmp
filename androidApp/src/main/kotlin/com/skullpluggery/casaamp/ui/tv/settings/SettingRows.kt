package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.closesOnFocusChange
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

/** A line under a row: help in the secondary colour, or why something failed in the error colour. */
class RowNote(val text: String, val isError: Boolean = false)

@Composable
fun SettingRow(
    label: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: RowNote? = null,
    action: String? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = ExpandableRowHeight),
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
                Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.CenterVertically) {
                    Text(text = label, style = CasaType.body)
                    value?.let {
                        Text(
                            text = it,
                            style = CasaType.body,
                            color = CasaTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                }
                note?.let { Note(it) }
            }
            action?.let { Text(text = it, style = CasaType.body) }
        }
    }
}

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
   was. `onConfirm` says whether the field closes: if not, it stays open with the text and `refused`, or
   `note`, under it, and it closes once `value` changes. `field` replaces the plain text field, given
   the text, its focus and the confirm action.
   Focus moves between the row and the field while both are shown, so it is never dropped. */
@Composable
fun SettingEditRow(
    label: String,
    value: String,
    onConfirm: (String) -> Boolean,
    modifier: Modifier = Modifier,
    note: RowNote? = null,
    refused: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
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
            .background(if (editing) CasaTheme.colors.fill else Color.Transparent, CasaTheme.shapes.card)
            .onFocusChanged {
                if (editing && closesOnFocusChange(hadFocus, it.hasFocus)) close(false)
                hadFocus = it.hasFocus
            }
            .focusGroup(),
    ) {
        SettingRow(
            label = label,
            value = value,
            note = note.takeUnless { editing },
            onClick = {
                if (!editing) {
                    text.setTextAndPlaceCursorAtEnd(value)
                    openedWith = value
                }
                editing = !editing
            },
            modifier = Modifier.fillMaxWidth().focusRequester(rowFocus),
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
                val shown = refused?.takeIf { wasRefused }?.let { RowNote(it, isError = true) } ?: note
                shown?.let { Box(modifier = Modifier.padding(horizontal = CasaSpace.medium)) { Note(it) } }
            }
        }
    }
}

@Composable
private fun SettingRowsPreview(spec: ThemeSpec) {
    CasaThemePreview(spec) {
        CasaAmpTheme {
            Column(
                modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal),
                verticalArrangement = Arrangement.spacedBy(CasaSpace.large),
            ) {
                val width = Modifier.width(previewWidth)
                SettingRow(label = stringResource(R.string.settings_server), value = "Living Room Server · 2.10.16", onClick = {}, modifier = width)
                SettingEditRow(
                    label = stringResource(R.string.settings_server_address),
                    value = "https://music.example.com",
                    onConfirm = { true },
                    note = RowNote(stringResource(R.string.error_unreachable), isError = true),
                    modifier = width,
                )
                SettingRow(
                    label = stringResource(R.string.settings_signed_in_as),
                    value = "listener",
                    action = stringResource(R.string.settings_sign_out),
                    onClick = {},
                    modifier = width,
                )
                SettingRow(label = stringResource(R.string.settings_licences), value = null, onClick = {}, modifier = width)
            }
        }
    }
}

private val previewWidth = 640.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingRowsDynamicPreview() = SettingRowsPreview(Themes.dynamic)

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingRowsVinylPreview() = SettingRowsPreview(Themes.vinyl)
