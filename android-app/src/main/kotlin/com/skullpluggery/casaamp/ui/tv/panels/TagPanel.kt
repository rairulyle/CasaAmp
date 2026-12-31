package com.skullpluggery.casaamp.ui.tv.panels

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.tags.PlayTag
import com.skullpluggery.casaamp.core.tags.TAG_MAX_VOLUME
import com.skullpluggery.casaamp.core.tags.encodePlayTag
import com.skullpluggery.casaamp.tags.TagWriteResult
import com.skullpluggery.casaamp.tags.WritesTags
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.ChoiceRows
import com.skullpluggery.casaamp.ui.common.MenuAnchor
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.wordsChange
import com.skullpluggery.casaamp.ui.tv.settings.OpensInPlace
import com.skullpluggery.casaamp.ui.tv.settings.SettingRow

private const val VOLUME_CHOICE_STEP = 10
private val tagIconSize = 48.dp

/* What is about to be written: an album or playlist by its uri, or else the speaker with the id `speakerId`. */
data class TagSubject(val name: String, val item: String? = null, val speakerId: String? = null)

internal val volumeChoices: List<Int?> = listOf(null) + (VOLUME_CHOICE_STEP..TAG_MAX_VOLUME step VOLUME_CHOICE_STEP)

/* Null first: the tag then names no speaker. */
internal fun speakerChoices(speakers: List<Player>): List<String?> =
    listOf(null) + speakers.map { it.playerId }.filter { encodePlayTag(PlayTag(speaker = it)) != null }

@StringRes
internal fun textOf(result: TagWriteResult?): Int = when (result) {
    null -> R.string.tag_hold
    TagWriteResult.WRITTEN -> R.string.tag_written
    TagWriteResult.NOT_WRITABLE -> R.string.tag_not_writable
    TagWriteResult.TOO_SMALL -> R.string.tag_too_small
    TagWriteResult.FAILED -> R.string.tag_write_failed
}

@Composable
fun TagPanel(visible: Boolean, subject: TagSubject?, speakers: List<Player>, message: PlaybackMessage?, onClose: () -> Unit) {
    AppPanel(visible = visible, title = stringResource(R.string.action_write_tag), subtitle = subject?.name, message = message, onClose = onClose) {
        if (subject != null) TagContent(subject, speakers, writes = visible)
    }
}

@Composable
private fun ColumnScope.TagContent(subject: TagSubject, speakers: List<Player>, writes: Boolean) {
    var speakerId by remember(subject) { mutableStateOf(subject.speakerId) }
    var volume by remember(subject) { mutableStateOf<Int?>(null) }
    val text = encodePlayTag(PlayTag(subject.item, speakerId, volume))
    var result by remember(text) { mutableStateOf<TagWriteResult?>(null) }
    if (writes && text != null) WritesTags(text) { result = it }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.tryRequestFocus() }
    val first = Modifier.focusRequester(firstFocus)
    Column(modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(CasaSpace.small)) {
        if (subject.speakerId == null) {
            TagChoice(
                icon = AppIcons.Speaker,
                label = R.string.tag_speaker,
                options = speakerChoices(speakers),
                current = speakerId,
                text = { id -> speakers.firstOrNull { it.playerId == id }?.name ?: id ?: stringResource(R.string.tag_speaker_selected) },
                onChoose = { speakerId = it },
                modifier = first,
            )
        }
        TagChoice(
            icon = AppIcons.Volume,
            label = R.string.speaker_volume,
            options = volumeChoices,
            current = volume,
            text = { level -> level?.let { stringResource(R.string.tag_volume_value, it) } ?: stringResource(R.string.tag_volume_unchanged) },
            onChoose = { volume = it },
            modifier = if (subject.speakerId == null) Modifier else first,
        )
        TagStatus(result)
    }
}

@Composable
private fun <T> TagChoice(
    icon: AppIcon,
    @StringRes label: Int,
    options: List<T>,
    current: T,
    text: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    modifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    MenuAnchor(
        menu = { close ->
            ChoiceRows(options, current, label = text, onChoose = {
                close()
                onChoose(it)
            })
        },
        staysVisible = true,
        onOpen = { open = it },
    ) { openMenu ->
        SettingRow(icon = icon, label = stringResource(label), detail = text(current), onClick = openMenu, modifier = modifier, end = { OpensInPlace(open) })
    }
}

@Composable
private fun TagStatus(result: TagWriteResult?) {
    val motion = LocalEffects.current.motion
    val tint by animateColorAsState(
        if (result == TagWriteResult.WRITTEN) CasaTheme.colors.accent else CasaTheme.colors.textSecondary,
        if (motion) CasaMotion.destinationLights() else snap(),
        label = "tag",
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = CasaSpace.large, horizontal = CasaSpace.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CasaSpace.medium),
    ) {
        CasaIcon(
            icon = AppIcons.Tag,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(tagIconSize),
        )
        AnimatedContent(
            targetState = result,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            transitionSpec = { wordsChange(motion) },
            contentAlignment = Alignment.TopCenter,
            label = "tagStatus",
        ) { shown ->
            Text(
                text = stringResource(textOf(shown)),
                style = CasaType.body,
                color = if (shown == null || shown == TagWriteResult.WRITTEN) CasaTheme.colors.text else CasaTheme.colors.error,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(device = "id:pixel_9")
@Composable
private fun TagPanelPreview() {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background)) {
            TagPanel(visible = true, subject = TagSubject("Midnight Avenue", item = "library://album/21"), speakers = emptyList(), message = null, onClose = {})
        }
    }
}
