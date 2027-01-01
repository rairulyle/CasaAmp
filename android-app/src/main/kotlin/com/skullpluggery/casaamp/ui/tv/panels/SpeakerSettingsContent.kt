package com.skullpluggery.casaamp.ui.tv.panels

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.CasaTextField
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.settings.SaveButton
import com.skullpluggery.casaamp.ui.tv.settings.SettingChoiceRow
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

private val rowGap = CasaSpace.small

/* A speaker's own settings, in place of the list of speakers. Without `all` the account may change only the crossfade. */
@Composable
internal fun ColumnScope.SpeakerSettingsContent(
    inFront: Boolean,
    name: String,
    all: Boolean,
    channels: ChannelSetting?,
    sound: SoundRows,
    onRename: (String) -> Boolean,
    onChannels: (OutputChannels) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(all, inFront) { if (inFront) first.tryRequestFocus() }
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
            .verticalScroll(scroll)
            .padding(start = CasaSpace.small, end = CasaSpace.small, bottom = CasaSpace.small),
    ) {
        if (all) {
            SettingEditRow(
                icon = AppIcons.Speaker,
                label = stringResource(R.string.settings_speaker_name),
                value = name,
                refused = stringResource(R.string.settings_speaker_name_empty),
                onConfirm = onRename,
                field = { NameField(it) },
                modifier = Modifier.padding(top = rowGap).focusRequester(first),
            )
        }
        Sound(sound, all, if (all) Modifier else Modifier.focusRequester(first))
        val offered = channels?.takeIf { all }
        val shown = lastOf(offered)
        ComingRow(visible = offered != null, gap = rowGap) { shown?.let { Channels(it.current, onChannels) } }
    }
}

@Composable
private fun Sound(rows: SoundRows, all: Boolean, crossfadeModifier: Modifier) {
    val normalizes = rows.settings?.normalizes?.takeIf { all }
    val crossfades = rows.crossfades
    val length = rows.settings?.crossfade
    val fixed = (length as? CrossfadeLength.Fixed)?.takeIf { crossfades == true }
    val leader = rows.leader?.takeIf { normalizes != null || crossfades != null }

    val shownNormalizes = lastOf(normalizes)
    ComingRow(visible = normalizes != null, gap = rowGap) {
        shownNormalizes?.let {
            SettingToggle(AppIcons.Normalize, stringResource(R.string.audio_normalisation), stringResource(R.string.speaker_normalization_help), it, rows.normalize)
        }
    }
    val shownCrossfades = lastOf(crossfades)
    ComingRow(visible = crossfades != null, gap = rowGap) {
        shownCrossfades?.let {
            val help = stringResource(if (it && length == CrossfadeLength.Smart) R.string.speaker_crossfade_smart else R.string.speaker_crossfade_help)
            SettingToggle(AppIcons.Crossfade, stringResource(R.string.audio_crossfade), help, it, rows.crossfade, crossfadeModifier)
        }
    }
    val shownLength = lastOf(fixed)
    ComingRow(visible = fixed != null, gap = rowGap) {
        shownLength?.let {
            SettingStepRow(
                icon = AppIcons.CrossfadeLength,
                label = stringResource(R.string.speaker_crossfade_length),
                help = stringResource(R.string.speaker_crossfade_length_help),
                value = stringResource(R.string.speaker_crossfade_seconds, it.seconds),
                less = stringResource(R.string.speaker_crossfade_shorter),
                more = stringResource(R.string.speaker_crossfade_longer),
                onStep = rows.stepLength,
            )
        }
    }
    val shownLeader = lastOf(leader)
    ComingRow(visible = leader != null, gap = rowGap) { shownLeader?.let { Caption(stringResource(R.string.speaker_sound_follows, it)) } }
}

@Composable
private fun Caption(text: String) =
    Text(text = text, style = CasaType.small, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(horizontal = CasaSpace.medium))

@Composable
private fun NameField(edit: SettingEdit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CasaTextField(state = edit.text, focusRequester = edit.focus, onImeAction = edit.confirm, textStyle = CasaType.caption, modifier = Modifier.weight(1f))
        SaveButton(edit, gap = CasaSpace.control)
    }
    edit.note()
}

@Composable
private fun Channels(current: OutputChannels?, onChoose: (OutputChannels) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
        SettingsHeading(stringResource(R.string.speaker_channels), Modifier.padding(top = CasaSpace.control))
        OutputChannels.entries.forEach { option ->
            SettingChoiceRow(text = stringResource(option.label), chosen = option == current, onClick = { onChoose(option) })
        }
        Caption(stringResource(R.string.speaker_channels_help))
    }
}
