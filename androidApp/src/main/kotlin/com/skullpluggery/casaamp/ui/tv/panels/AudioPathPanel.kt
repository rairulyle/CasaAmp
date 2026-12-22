package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Speaker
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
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
import com.skullpluggery.casaamp.ui.common.PathStageRows
import com.skullpluggery.casaamp.ui.common.StageKind
import com.skullpluggery.casaamp.ui.common.pathSheetOf
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val ringSize = 96.dp
private val ringStroke = 8.dp
private val stageIconSize = 20.dp
private val stageMarkSize = 36.dp
private val connectorWidth = 2.dp
private const val FULL_SCORE = 100f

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
            PathContent(path.score, sheet, first, visible)
        }
    }
}

@Composable
private fun ColumnScope.PathContent(score: Int?, sheet: PathSheet, first: FocusRequester, visible: Boolean) {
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
        Block(Modifier.focusRequester(first)) { Summary(score, sheet) }
        sheet.stages.forEachIndexed { index, stage ->
            Block { Stage(stage, last = index == sheet.stages.lastIndex) }
        }
        if (sheet.deductions.isNotEmpty()) {
            Block {
                Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                    Text(text = stringResource(R.string.audio_path_why), style = CasaType.rowTitle, color = CasaTheme.colors.text)
                    sheet.deductions.forEach { Deduction(it) }
                }
            }
        }
        sheet.closing?.let { Block { Text(text = it, style = CasaType.caption, color = CasaTheme.colors.textSecondary) } }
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
private fun Summary(score: Int?, sheet: PathSheet) {
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.large), verticalAlignment = Alignment.CenterVertically) {
        ScoreRing(score, sheet.score)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
            Text(text = sheet.rating, style = CasaType.rowTitle, color = CasaTheme.colors.text)
            sheet.verdict?.let { Text(text = it, style = CasaType.body, color = CasaTheme.colors.textSecondary) }
        }
    }
}

@Composable
private fun ScoreRing(score: Int?, label: String) {
    val track = CasaTheme.colors.track
    val accent = CasaTheme.colors.accent
    Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = ringStroke.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arcSize = size.copy(width = size.width - stroke.width, height = size.height - stroke.width)
            val topLeft = Offset(inset, inset)
            drawArc(track, startAngle = 0f, sweepAngle = 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            score?.takeIf { it > 0 }?.let {
                drawArc(accent, startAngle = -90f, sweepAngle = 360f * it / FULL_SCORE, useCenter = false, topLeft = topLeft, size = arcSize, style = stroke)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, style = CasaType.screenTitle, color = CasaTheme.colors.text)
            Text(text = stringResource(R.string.audio_path_out_of), style = CasaType.caption, color = CasaTheme.colors.textTertiary)
        }
    }
}

private fun StageKind.icon(): ImageVector = when (this) {
    StageKind.SOURCE -> Icons.Rounded.Album
    StageKind.SERVER -> Icons.Rounded.Dns
    StageKind.DELIVERY -> Icons.Rounded.SettingsEthernet
    StageKind.DECODER -> Icons.Rounded.Memory
    StageKind.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
    StageKind.OUTPUT -> Icons.Rounded.Speaker
}

@Composable
private fun Stage(stage: PathStageRows, last: Boolean) {
    Row(modifier = Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium)) {
        Column(modifier = Modifier.fillMaxHeight().width(stageMarkSize), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(modifier = Modifier.size(stageMarkSize).background(CasaTheme.colors.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(imageVector = stage.kind.icon(), contentDescription = null, tint = CasaTheme.colors.text, modifier = Modifier.size(stageIconSize))
            }
            if (!last) {
                Box(modifier = Modifier.weight(1f).width(connectorWidth).padding(top = CasaSpace.small).background(CasaTheme.colors.outline))
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CasaSpace.small / 2)) {
            Text(text = stage.heading.uppercase(), style = CasaType.badge, color = CasaTheme.colors.textTertiary, modifier = Modifier.padding(top = CasaSpace.small))
            stage.facts.forEach { Fact(it) }
            stage.note?.let { Text(text = it, style = CasaType.caption, color = CasaTheme.colors.textSecondary) }
        }
    }
}

@Composable
private fun Fact(fact: PathFactRow) {
    val labelStyle = SpanStyle(color = CasaTheme.colors.text, fontWeight = FontWeight.SemiBold)
    Text(
        text = buildAnnotatedString {
            withStyle(labelStyle) { append(stringResource(R.string.audio_fact_line_label, fact.label)) }
            append(fact.value)
        },
        style = CasaType.body,
        color = CasaTheme.colors.textSecondary,
    )
}

@Composable
private fun Deduction(row: PathFactRow) {
    Row(horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium), verticalAlignment = Alignment.CenterVertically) {
        Text(text = row.label, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.weight(1f))
        Text(text = row.value, style = CasaType.timecode, color = CasaTheme.colors.text)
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
