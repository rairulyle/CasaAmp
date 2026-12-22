package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.DspDetails
import com.skullpluggery.casaamp.core.model.DspState
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.PathFactRow
import com.skullpluggery.casaamp.ui.common.PathSheet
import com.skullpluggery.casaamp.ui.common.pathSheetOf
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

@Composable
fun AudioPathPanel(visible: Boolean, path: AudioPath?, onClose: () -> Unit) {
    SidePanel(visible = visible, title = stringResource(R.string.audio_path_title), onClose = onClose) {
        val first = remember { FocusRequester() }
        LaunchedEffect(path == null, visible) { if (visible) first.tryRequestFocus() }
        if (path == null) {
            PanelMessage(text = stringResource(R.string.audio_path_nothing), focus = first)
        } else {
            val strings = rememberStrings()
            val sheet = remember(path, strings) { pathSheetOf(path, strings) }
            PathContent(sheet, first, visible)
        }
    }
}

@Composable
private fun ColumnScope.PathContent(sheet: PathSheet, first: FocusRequester, visible: Boolean) {
    val scroll = rememberScrollState()
    /* A new path can drop the block that held focus (the deductions, a stage); focus then goes back to the top. */
    var focusInside by remember { mutableStateOf(false) }
    val heldWhenChanged = remember(sheet) { focusInside }
    LaunchedEffect(sheet) { if (visible && heldWhenChanged && !focusInside) first.tryRequestFocus() }
    Column(
        modifier = Modifier
            .weight(1f)
            .onFocusChanged { focusInside = it.hasFocus }
            .fillMaxWidth()
            .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
            .verticalScroll(scroll)
            .padding(CasaSpace.small),
        verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
    ) {
        Block(Modifier.focusRequester(first)) { Summary(sheet) }
        sheet.stages.forEach { stage ->
            Divider()
            Block { Section(stage.heading, stage.facts, note = stage.note) }
        }
        if (sheet.deductions.isNotEmpty()) {
            Divider()
            Block { Section(stringResource(R.string.audio_path_why), sheet.deductions, longLabels = true) }
        }
        sheet.closing?.let {
            Divider()
            Block { Text(text = it, style = CasaType.caption, color = CasaTheme.colors.textSecondary) }
        }
    }
}

@Composable
private fun Block(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
            .focusable()
            .padding(CasaSpace.control),
    ) { content() }
}

@Composable
private fun Divider() {
    Box(modifier = Modifier.padding(horizontal = CasaSpace.control).fillMaxWidth().height(CasaSpace.hairline).background(CasaTheme.colors.outline))
}

@Composable
private fun Summary(sheet: PathSheet) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
            Text(text = sheet.score, style = CasaType.hero, color = CasaTheme.colors.text, modifier = Modifier.alignByBaseline())
            Text(
                text = stringResource(R.string.audio_path_out_of),
                style = CasaType.body,
                color = CasaTheme.colors.textTertiary,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Text(text = sheet.rating, style = CasaType.rowTitle, color = CasaTheme.colors.text)
        sheet.verdict?.let {
            Text(text = it, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(top = CasaSpace.small))
        }
    }
}

@Composable
private fun Section(heading: String, rows: List<PathFactRow>, note: String? = null, longLabels: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Text(text = heading.uppercase(), style = CasaType.badge, color = CasaTheme.colors.textTertiary)
        rows.forEach { TableRow(it, longLabels) }
        note?.let { Text(text = it, style = CasaType.caption, color = CasaTheme.colors.textSecondary) }
    }
}

/* The side that can be long takes what the other leaves and wraps: a fact's value, or with `longLabel` a deduction's reason. */
@Composable
private fun TableRow(row: PathFactRow, longLabel: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        val rest = Modifier.weight(1f)
        Text(text = row.label, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = (if (longLabel) rest else Modifier).alignByBaseline())
        Text(
            text = row.value,
            style = CasaType.body,
            color = CasaTheme.colors.text,
            textAlign = TextAlign.End,
            modifier = (if (longLabel) Modifier else rest).alignByBaseline(),
        )
    }
}

private val previewNames = ProviderNames(mapOf("qobuz--a" to "Qobuz"), emptyMap())

private fun previewStream(
    source: AudioFormat,
    delivered: AudioFormat = source,
    quality: AudioQuality = AudioQuality.LOSSLESS,
    bitPerfect: Boolean = true,
    normalisedGain: Double? = null,
    chain: Boolean = true,
) = StreamDetails(
    provider = "qobuz--a",
    audioFormat = source,
    audioProcessing = AudioProcessing(
        AudioFidelity(quality, null),
        QueueProcessing(
            pcmFormat = AudioFormat("s16le", source.sampleRate, 16),
            normalization = normalisedGain?.let { Normalization(NormalizationMode.MEASUREMENT_ONLY, appliedGainDb = it) },
            crossfadeMode = CrossfadeMode.DISABLED,
        ),
        listOf(OutputDetails(listOf("living"), DspDetails(DspState.DISABLED), delivered, AudioFidelity(quality, bitPerfect))),
    ).takeIf { chain },
)

private val cd = AudioFormat("flac", 44100, 16)

@Composable
private fun AudioPathPreview(path: AudioPath?) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop(browsing = false)
                AudioPathPanel(visible = true, path = path, onClose = {})
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathThisDeviceBitPerfectPreview() = AudioPathPreview(
    audioPathOf(
        previewStream(cd),
        "living",
        "living",
        LocalStage(StreamQualityInfo("FLAC", 44100, 16), OutputFormat(44100, 16, fromDevice = true), 100, muted = false),
        previewNames,
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathResampledNormalisedPreview() = AudioPathPreview(
    audioPathOf(
        previewStream(AudioFormat("flac", 96000, 24), AudioFormat("flac", 48000, 24), AudioQuality.HI_RES, bitPerfect = false, normalisedGain = -6.2),
        "living",
        "living",
        null,
        previewNames,
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathLossySourcePreview() = AudioPathPreview(
    audioPathOf(previewStream(AudioFormat("mp3", 44100, 16, bitRate = 128), cd, AudioQuality.LOW, bitPerfect = false), "living", "living", null, previewNames),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathNoChainPreview() = AudioPathPreview(audioPathOf(previewStream(cd, chain = false), "living", "living", null, previewNames))

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathAnotherSpeakerPreview() = AudioPathPreview(audioPathOf(previewStream(cd), "living", "living", null, previewNames))

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathNothingPreview() = AudioPathPreview(null)
