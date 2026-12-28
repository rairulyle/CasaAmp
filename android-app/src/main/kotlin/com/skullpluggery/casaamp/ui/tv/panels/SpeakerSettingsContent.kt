package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.players.ChannelSetting
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ChoiceRow
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SaveButton
import com.skullpluggery.casaamp.ui.tv.settings.SettingEdit
import com.skullpluggery.casaamp.ui.tv.settings.SettingEditRow
import com.skullpluggery.casaamp.ui.tv.settings.SettingsHeading

@get:StringRes
internal val OutputChannels.label: Int
    get() = when (this) {
        OutputChannels.STEREO -> R.string.speaker_channels_stereo
        OutputChannels.LEFT -> R.string.speaker_channels_left
        OutputChannels.RIGHT -> R.string.speaker_channels_right
    }

/* A speaker's own settings, in place of the list of speakers. Back returns to it. */
@Composable
internal fun ColumnScope.SpeakerSettingsContent(
    name: String,
    channels: ChannelSetting?,
    onRename: (String) -> Boolean,
    onChannels: (OutputChannels) -> Unit,
    onBack: () -> Unit,
) {
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { nameFocus.tryRequestFocus() }
    BackHandler(onBack = onBack)
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
            .verticalScroll(scroll)
            .padding(CasaSpace.small),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        SettingEditRow(
            icon = Icons.Rounded.Speaker,
            label = stringResource(R.string.settings_speaker_name),
            value = name,
            refused = stringResource(R.string.settings_speaker_name_empty),
            onConfirm = onRename,
            field = { NameField(it) },
            modifier = Modifier.focusRequester(nameFocus),
        )
        channels?.let { Channels(it.current, onChannels) }
    }
}

@Composable
private fun NameField(edit: SettingEdit) {
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
        CasaTextField(state = edit.text, focusRequester = edit.focus, onImeAction = edit.confirm, modifier = Modifier.weight(1f))
        SaveButton(edit)
    }
    edit.note()
}

@Composable
private fun Channels(current: OutputChannels?, onChoose: (OutputChannels) -> Unit) {
    SettingsHeading(stringResource(R.string.speaker_channels), Modifier.padding(top = CasaSpace.control))
    OutputChannels.entries.forEach { option ->
        ChoiceRow(text = stringResource(option.label), chosen = option == current, onClick = { onChoose(option) })
    }
    Text(
        text = stringResource(R.string.speaker_channels_help),
        style = CasaType.caption,
        color = CasaTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = CasaSpace.medium),
    )
}
