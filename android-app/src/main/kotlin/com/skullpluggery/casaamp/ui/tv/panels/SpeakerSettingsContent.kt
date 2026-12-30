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
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Timer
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
import com.skullpluggery.casaamp.core.players.CrossfadeLength
import com.skullpluggery.casaamp.core.players.OutputChannels
import com.skullpluggery.casaamp.core.players.SoundSettings
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ChoiceRow
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SaveButton
import com.skullpluggery.casaamp.ui.tv.settings.SettingEdit
import com.skullpluggery.casaamp.ui.tv.settings.SettingEditRow
import com.skullpluggery.casaamp.ui.tv.settings.SettingStepRow
import com.skullpluggery.casaamp.ui.tv.settings.SettingToggle
import com.skullpluggery.casaamp.ui.tv.settings.SettingsHeading

@get:StringRes
internal val OutputChannels.label: Int
    get() = when (this) {
        OutputChannels.STEREO -> R.string.speaker_channels_stereo
        OutputChannels.LEFT -> R.string.speaker_channels_left
        OutputChannels.RIGHT -> R.string.speaker_channels_right
    }

/* `leader` is the speaker this one plays along with, whose own settings then count. */
internal class SoundRows(
    val settings: SoundSettings?,
    val crossfades: Boolean?,
    val leader: String?,
    val normalize: (Boolean) -> Unit,
    val crossfade: (Boolean) -> Unit,
    val stepLength: (longer: Boolean) -> Unit,
)

/* A speaker's own settings, in place of the list of speakers. Back returns to it. */
@Composable
internal fun ColumnScope.SpeakerSettingsContent(
    name: String,
    channels: ChannelSetting?,
    sound: SoundRows,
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
        Sound(sound)
        channels?.let { Channels(it.current, onChannels) }
    }
}

@Composable
private fun Sound(rows: SoundRows) {
    rows.settings?.normalizes?.let {
        SettingToggle(Icons.Rounded.Equalizer, stringResource(R.string.audio_normalisation), stringResource(R.string.speaker_normalization_help), it, rows.normalize)
    }
    rows.crossfades?.let {
        val length = rows.settings?.crossfade
        val help = stringResource(if (it && length == CrossfadeLength.Smart) R.string.speaker_crossfade_smart else R.string.speaker_crossfade_help)
        SettingToggle(Icons.Rounded.JoinInner, stringResource(R.string.audio_crossfade), help, it, rows.crossfade)
        if (it && length is CrossfadeLength.Fixed) {
            SettingStepRow(
                icon = Icons.Rounded.Timer,
                label = stringResource(R.string.speaker_crossfade_length),
                help = stringResource(R.string.speaker_crossfade_length_help),
                value = stringResource(R.string.speaker_crossfade_seconds, length.seconds),
                less = stringResource(R.string.speaker_crossfade_shorter),
                more = stringResource(R.string.speaker_crossfade_longer),
                onStep = rows.stepLength,
            )
        }
    }
    if (rows.leader != null && (rows.settings?.normalizes != null || rows.crossfades != null)) Caption(stringResource(R.string.speaker_sound_follows, rows.leader))
}

@Composable
private fun Caption(text: String) =
    Text(text = text, style = CasaType.caption, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = CasaSpace.medium))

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
    Caption(stringResource(R.string.speaker_channels_help))
}
