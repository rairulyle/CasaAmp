package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaIconButton
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.FieldButtonIconSize
import com.skullpluggery.casaamp.ui.common.FieldButtonSize
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.Stepper
import com.skullpluggery.casaamp.ui.common.StepperWidth
import com.skullpluggery.casaamp.ui.common.clearOfKeyboard
import com.skullpluggery.casaamp.ui.common.closesOnFocusChange
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val rowIconSize = 24.dp
private const val HALF_TURN = 180f

/* What a step row's icon and buttons take beside its words, and the least that leaves these readable. */
private val besideStepWords = rowIconSize + CasaSpace.medium * 2 + StepperWidth
private const val STEP_WORDS_EMS = 10f

@Immutable
class SettingRowSize(val label: TextStyle, val detail: TextStyle, val value: TextStyle, val height: Dp) {
    companion object {
        val InPanel = SettingRowSize(CasaType.body, CasaType.caption, CasaType.timecode, ExpandableRowHeight)
        val InSettings = SettingRowSize(CasaType.caption, CasaType.small, CasaType.caption.copy(fontFeatureSettings = CasaType.timecode.fontFeatureSettings), 56.dp)
    }
}

/* A panel's setting rows stand among rows of other lists, whose size they keep. */
val LocalSettingRowSize = staticCompositionLocalOf { SettingRowSize.InPanel }

/** A line under a row: what it is doing in the secondary colour, or why something failed in the error colour. */
class RowNote(val text: String, val isError: Boolean = false)

@Composable
fun SettingsHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = LocalSettingRowSize.current.detail,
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
    icon: AppIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    detailInFull: Boolean = false,
    note: RowNote? = null,
    end: @Composable () -> Unit = {},
) {
    val lines = if (LocalWindowLayout.current.television) 1 else 3
    val size = LocalSettingRowSize.current
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = size.height),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = size.height).padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(icon)
            Column(modifier = Modifier.weight(1f)) {
                ChangingText(text = label, style = size.label, maxLines = lines)
                ComingRow(visible = detail != null) {
                    lastOf(detail)?.let { ChangingText(text = it, style = size.detail, color = CasaTheme.colors.textSecondary, maxLines = if (detailInFull) Int.MAX_VALUE else lines) }
                }
                ComingNote(note)
            }
            end()
        }
    }
}

/* Not a SettingRow, whose whole surface is one button: this one holds two, under its words where these would keep too
   little room beside them. */
@Composable
fun SettingStepRow(
    icon: AppIcon,
    label: String,
    help: String,
    value: String,
    less: String,
    more: String,
    onStep: (up: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = LocalSettingRowSize.current
    BoxWithConstraints(modifier = modifier.focusGroup().fillMaxWidth().padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small)) {
        val beside = maxWidth - besideStepWords >= LocalWindowLayout.current.emsOf(size.label, STEP_WORDS_EMS)
        val stepper = @Composable { Stepper(value = value, less = less, more = more, onStep = onStep, valueStyle = size.value) }
        Row(
            modifier = Modifier.heightIn(min = size.height - CasaSpace.small * 2),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = label, style = size.label, color = CasaTheme.colors.text)
                Text(text = help, style = size.detail, color = CasaTheme.colors.textSecondary)
                if (!beside) stepper()
            }
            if (beside) stepper()
        }
    }
}

@Composable
fun SettingIcon(icon: AppIcon, modifier: Modifier = Modifier) {
    CasaIcon(icon = icon, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = modifier.size(rowIconSize))
}

@Composable
fun OpensInPlace(open: Boolean) {
    val turned by animateFloatAsState(if (open) HALF_TURN else 0f, if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "opensInPlace")
    SettingIcon(AppIcons.Expand, Modifier.graphicsLayer { rotationZ = turned })
}

@Composable
fun OpensScreen() = SettingIcon(AppIcons.OpensPage)

@Composable
private fun ComingNote(note: RowNote?, modifier: Modifier = Modifier, gap: Dp = 0.dp) = ComingRow(visible = note != null, gap = gap) {
    lastOf(note)?.let {
        ChangingText(text = it.text, style = LocalSettingRowSize.current.detail, color = if (it.isError) CasaTheme.colors.error else CasaTheme.colors.textSecondary, modifier = modifier)
    }
}

/* What a row's open editor gives its field. `unsaved` is whether the text differs from the value; `note` goes right
   under the text field. */
class SettingEdit(
    val text: TextFieldState,
    val focus: FocusRequester,
    val confirm: () -> Unit,
    val unsaved: Boolean,
    val note: @Composable () -> Unit,
)

/* What leaving the editor would lose: not what was `sent` to be saved, which has a note of its own if it fails. */
internal fun unsavedText(text: String, value: String, sent: String?): String? =
    text.trim().takeIf { it.isNotEmpty() && it != value && it != sent?.trim() }

/* `gap` is the space before it, which comes and goes with it. */
@Composable
fun SaveButton(edit: SettingEdit, gap: Dp = 0.dp) = ComingBeside(visible = edit.unsaved, gap = gap) {
    CasaIconButton(
        icon = AppIcons.Check,
        contentDescription = stringResource(R.string.settings_save),
        onClick = edit.confirm,
        size = FieldButtonSize,
        iconSize = FieldButtonIconSize,
    )
}

/* OK opens a field under the row with the value in it, and OK again opens the keyboard, as on the Connect
   screen. The keyboard's Done and the save button confirm; Back, or focus leaving the row and its field, leaves the
   value as it was, and the row then names the text that was not saved and opens with it again; Back once more with
   that text unchanged drops it. `onConfirm` says whether the field closes: if not, it stays open with the text and `refused`, `note` or `help` under it, and it
   closes once `value` changes.
   Focus moves between the row and the field while both are shown, so it is never dropped. */
/* What is typed in on a television stands clear of the settings' lower edge, where a row that is cut fades out. */
@Composable
internal fun Modifier.typedIn(): Modifier = if (LocalWindowLayout.current.television) clearOfKeyboard(below = ExpandableRowHeight) else this

@Composable
fun SettingEditRow(
    icon: AppIcon,
    label: String,
    value: String,
    onConfirm: (String) -> Boolean,
    modifier: Modifier = Modifier,
    note: RowNote? = null,
    help: String? = null,
    refused: String? = null,
    onOpen: () -> Unit = {},
    field: @Composable (SettingEdit) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var wasRefused by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    var openedWith by remember { mutableStateOf(value) }
    var sent by remember { mutableStateOf<String?>(null) }
    var notSaved by rememberSaveable { mutableStateOf<String?>(null) }
    val rowFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val text = remember { TextFieldState() }
    val close = { keepFocus: Boolean ->
        if (keepFocus) rowFocus.tryRequestFocus()
        notSaved = unsavedText(text.text.toString(), value, sent)?.takeUnless { keepFocus && it == notSaved }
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
            note = (notSaved?.let { RowNote(stringResource(R.string.settings_not_saved, it), isError = true) } ?: note).takeUnless { editing },
            onClick = {
                if (!editing) {
                    text.setTextAndPlaceCursorAtEnd(notSaved ?: value)
                    openedWith = value
                    sent = null
                    onOpen()
                    editing = true
                } else {
                    close(true)
                }
            },
            modifier = Modifier.focusRequester(rowFocus),
            end = { OpensInPlace(open = editing) },
        )
        ComingRow(visible = editing) {
            Column(modifier = Modifier.padding(CasaSpace.small)) {
                val confirm = {
                    val entered = text.text.toString()
                    sent = entered
                    if (onConfirm(entered)) close(true) else wasRefused = true
                }
                val shown = refused?.takeIf { wasRefused }?.let { RowNote(it, isError = true) } ?: note ?: help?.let { RowNote(it) }
                field(
                    SettingEdit(text, fieldFocus, confirm, unsaved = text.text.toString() != value) {
                        ComingNote(shown, Modifier.padding(horizontal = CasaSpace.medium), gap = CasaSpace.small)
                    },
                )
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
                        field = { edit -> CasaTextField(state = edit.text, focusRequester = edit.focus, onImeAction = edit.confirm) },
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
