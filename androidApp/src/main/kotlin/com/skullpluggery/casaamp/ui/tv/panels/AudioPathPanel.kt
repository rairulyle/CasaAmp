package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.MAX_STARS
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.ServerSetting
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
import com.skullpluggery.casaamp.core.model.OutputProtocol
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.model.StreamQualityInfo
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.QualityBadge
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.AnchoredMenu
import com.skullpluggery.casaamp.ui.common.MenuRow
import com.skullpluggery.casaamp.ui.common.PathChange
import com.skullpluggery.casaamp.ui.common.PathFactRow
import com.skullpluggery.casaamp.ui.common.PathFixAction
import com.skullpluggery.casaamp.ui.common.PathSheet
import com.skullpluggery.casaamp.ui.common.PathStageRows
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.QualityClass
import com.skullpluggery.casaamp.ui.common.pathSheetOf
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.shortNumber
import com.skullpluggery.casaamp.ui.common.tierLabel
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private val verdictStarSize = 30.dp
private val changeStarSize = 18.dp
private const val HALF_STAR = 0.5

@Composable
fun AudioPathPanel(
    visible: Boolean,
    path: AudioPath?,
    fixes: Map<NotBitPerfectReason, PathFix>,
    message: PlaybackMessage?,
    onFix: (PathFix) -> Unit,
    onClose: () -> Unit,
) {
    SidePanel(visible = visible, title = stringResource(R.string.audio_path_title), message = message, onClose = onClose) {
        val first = remember { FocusRequester() }
        LaunchedEffect(path == null, visible) { if (visible) first.tryRequestFocus() }
        if (path == null) {
            PanelMessage(text = stringResource(R.string.audio_path_nothing), focus = first)
        } else {
            val strings = rememberStrings()
            val sheet = remember(path, fixes, strings) { pathSheetOf(path, strings, fixes) }
            PathContent(sheet, first, visible, onFix)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.PathContent(sheet: PathSheet, first: FocusRequester, visible: Boolean, onFix: (PathFix) -> Unit) {
    val scroll = rememberScrollState()
    /* A new path can drop the block that held focus (the changes, a stage); focus then goes back to the top. */
    var focusInside by remember { mutableStateOf(false) }
    val heldWhenChanged = remember(sheet) { focusInside }
    LaunchedEffect(sheet) { if (visible && heldWhenChanged && !focusInside) first.tryRequestFocus() }
    val scrolling = with(LocalDensity.current) { remember(this) { ScrollOnlyAsNeeded(margin = fadeLength.toPx()) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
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
            Block(sheet, Modifier.focusRequester(first)) { Summary(sheet) }
            if (sheet.changes.isNotEmpty()) {
                Divider()
                if (sheet.changes.any { it.fix != null }) {
                    Box(modifier = Modifier.padding(vertical = CasaSpace.control)) { Changes(sheet.changes, inset = CasaSpace.control, onFix) }
                } else {
                    Block(sheet) { Changes(sheet.changes, inset = 0.dp, onFix) }
                }
            }
            sheet.stages.forEach { stage ->
                Divider()
                Block(sheet) { Stage(stage) }
            }
            sheet.settings?.let { settings ->
                Divider()
                LinkRow(settings, onFix)
            }
        }
    }
}

/* The rating stays in view while its changes are walked through, where a TV list would move every focused row to one height. */
@OptIn(ExperimentalFoundationApi::class)
private class ScrollOnlyAsNeeded(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val below = offset + size + margin - containerSize
        val above = offset - margin
        return if (above < 0) above else below.coerceIn(0f, above)
    }
}

/* What stands above the focused block can grow with a new path and push it out of view, so it is brought back once the
   new path is laid out. */
@Composable
private fun Block(sheet: PathSheet, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val view = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(sheet) {
        withFrameNanos {}
        if (focused) view.bringIntoView()
    }
    Box(
        modifier = modifier
            .bringIntoViewRequester(view)
            .onFocusChanged { focused = it.isFocused }
            .fillMaxWidth()
            .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
            .focusable()
            .padding(CasaSpace.control),
    ) { content() }
}

@Composable
private fun LinkRow(action: PathFixAction, onFix: (PathFix) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
            .clickable(interactionSource = null, indication = null) { onFix(action.fix) }
            .padding(CasaSpace.control),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = action.label, style = CasaType.body, color = CasaTheme.colors.text, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = CasaTheme.colors.textSecondary, modifier = Modifier.size(changeStarSize))
    }
}

@Composable
private fun Divider() {
    Box(modifier = Modifier.padding(horizontal = CasaSpace.control).fillMaxWidth().height(CasaSpace.hairline).background(CasaTheme.colors.outline))
}

@Composable
private fun Summary(sheet: PathSheet) {
    val description = sheet.stars?.let { stringResource(R.string.audio_verdict_stars, shortNumber(it), MAX_STARS, sheet.verdict) } ?: sheet.verdict
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Stars(filled = sheet.stars ?: 0.0, modifier = Modifier.offset(x = -verdictStarSize / 12).clearAndSetSemantics { contentDescription = description })
        Column {
            Text(text = sheet.verdict, style = CasaType.hero, color = CasaTheme.colors.text, modifier = Modifier.clearAndSetSemantics {})
            sheet.subtitle?.let { Text(text = it, style = CasaType.body, color = CasaTheme.colors.textSecondary) }
        }
    }
}

/* The icon keeps a twelfth of its size free at each side, which would set the row off from the text under it. */
@Composable
private fun Stars(filled: Double, modifier: Modifier) {
    Row(modifier = modifier) {
        repeat(MAX_STARS) { index -> RatingStar(fill = (filled - index).coerceIn(0.0, 1.0).toFloat()) }
    }
}

@Composable
private fun RatingStar(fill: Float) {
    Box {
        if (fill < 1f) Star(verdictStarSize, CasaTheme.colors.track)
        if (fill > 0f) {
            Star(verdictStarSize, CasaTheme.colors.accent, Modifier.drawWithContent { clipRect(right = size.width * fill) { this@drawWithContent.drawContent() } })
        }
    }
}

@Composable
private fun Star(size: Dp, color: Color, modifier: Modifier = Modifier) =
    Icon(imageVector = Icons.Rounded.Star, contentDescription = null, tint = color, modifier = modifier.size(size))

@Composable
private fun Quality(quality: QualityClass) = when (quality) {
    is QualityClass.Badge -> QualityBadge(tier = quality.tier, label = stringResource(tierLabel(quality.tier)))
    is QualityClass.Word -> Text(text = quality.text, style = CasaType.body, color = CasaTheme.colors.text)
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text = text.uppercase(), style = CasaType.badge, color = CasaTheme.colors.textTertiary, modifier = modifier)

@Composable
private fun Changes(changes: List<PathChange>, inset: Dp, onFix: (PathFix) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small / 2)) {
        Heading(stringResource(R.string.audio_path_changes), Modifier.padding(horizontal = inset))
        val someFixable = changes.any { it.fix != null }
        changes.forEachIndexed { index, change ->
            key(change.fix ?: change.text) {
                val row = Modifier.padding(horizontal = inset, vertical = CasaSpace.small / 2)
                val color = when {
                    index == 0 -> CasaTheme.colors.text
                    change.cost > 0 -> CasaTheme.colors.textSecondary
                    else -> CasaTheme.colors.textTertiary
                }
                val content: @Composable RowScope.() -> Unit = {
                    Text(text = change.text, style = CasaType.body, color = color, modifier = Modifier.weight(1f))
                    if (change.cost > 0) StarsLost(change.cost, color)
                    if (someFixable) FixArrow(shown = change.fix != null)
                }
                if (change.fix == null) {
                    Row(modifier = row, verticalAlignment = Alignment.CenterVertically) { content() }
                } else {
                    FixableRow(change.fix, onFix, row, content)
                }
            }
        }
    }
}

/* Its room is kept on the rows without one, so the costs stay in one column. */
@Composable
private fun FixArrow(shown: Boolean) {
    Box(modifier = Modifier.size(changeStarSize)) {
        if (shown) Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = CasaTheme.colors.textSecondary)
    }
}

/* What this account may not change opens no menu: `onFix` then only says so. */
@Composable
private fun FixableRow(action: PathFixAction, onFix: (PathFix) -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    val refused = (action.fix as? PathFix.Server)?.allowed == false
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
                .clickable(interactionSource = null, indication = null, onClickLabel = action.label) { if (refused) onFix(action.fix) else open = true }
                .then(modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content()
        }
        if (open) {
            val first = remember { FocusRequester() }
            AnchoredMenu(onClose = { open = false }) {
                InitialFocusEffect { first.tryRequestFocus() }
                MenuRow(
                    text = action.label,
                    onClick = {
                        open = false
                        onFix(action.fix)
                    },
                    modifier = Modifier.focusRequester(first),
                )
            }
        }
    }
}

@Composable
private fun StarsLost(cost: Double, color: Color) {
    val description = stringResource(R.string.audio_stars_lost, shortNumber(cost), MAX_STARS)
    Row(modifier = Modifier.clearAndSetSemantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
        Text(text = "\u2212" + if (cost == HALF_STAR) "\u00BD" else shortNumber(cost), style = CasaType.body, color = color)
        Star(changeStarSize, color)
    }
}

@Composable
private fun Stage(stage: PathStageRows) {
    Column(verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
        Heading(stage.heading)
        stage.facts.forEach { FactRow(it) }
    }
}

/* The value can be long: it takes what the label leaves and wraps. */
@Composable
private fun FactRow(row: PathFactRow) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = if (row is PathFactRow.Quality) Alignment.CenterVertically else Alignment.Top,
    ) {
        Text(text = row.label, style = CasaType.body, color = CasaTheme.colors.textSecondary)
        when (row) {
            is PathFactRow.Quality -> Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Quality(row.value) }
            is PathFactRow.Words -> Text(
                text = row.value,
                style = CasaType.body,
                color = CasaTheme.colors.text,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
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

private val previewReceiver = OutputDevice("AV Receiver", OutputRoute.HDMI, maxSampleRate = 192000, maxBitDepth = 24)

private val previewSpeaker = Player("living", name = "Living Room", outputProtocols = listOf(OutputProtocol("a", "AirPlay")), activeOutputProtocol = "a")

private val previewFixes = mapOf<NotBitPerfectReason, PathFix>(
    NotBitPerfectReason.Normalisation to PathFix.Server(ServerSetting.NORMALISATION, "living", "Living Room", allowed = true),
)

private fun previewDevice(output: OutputFormat?, volume: Int = 100) = LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false)

@Composable
private fun AudioPathPreview(path: AudioPath?) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop(browsing = false)
                AudioPathPanel(visible = true, path = path, fixes = previewFixes, message = null, onFix = {}, onClose = {})
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathBitPerfectPreview() = AudioPathPreview(
    audioPathOf(previewStream(cd), "living", "living", previewDevice(OutputFormat(44100, 16, fromDevice = true, previewReceiver)), previewNames),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathExcellentPreview() = AudioPathPreview(
    audioPathOf(previewStream(cd, bitPerfect = false, normalisedGain = -6.2), "living", "living", previewDevice(OutputFormat(44100, 16, fromDevice = true), volume = 80), previewNames),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathGoodPreview() = AudioPathPreview(
    audioPathOf(
        previewStream(AudioFormat("flac", 96000, 24), AudioFormat("flac", 48000, 24), AudioQuality.HI_RES, bitPerfect = false, normalisedGain = -6.2),
        "living",
        "living",
        null,
        previewNames,
        previewSpeaker,
    ),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathFairPreview() = AudioPathPreview(
    audioPathOf(previewStream(AudioFormat("mp3", 44100, 16, bitRate = 320), cd, AudioQuality.STANDARD, bitPerfect = false), "living", "living", null, previewNames),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathPoorPreview() = AudioPathPreview(
    audioPathOf(previewStream(AudioFormat("mp3", 44100, 16, bitRate = 128), cd, AudioQuality.LOW, bitPerfect = false), "living", "living", null, previewNames),
)

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathNoVerdictPreview() = AudioPathPreview(audioPathOf(previewStream(cd, chain = false), "living", "living", null, previewNames))

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathNothingPreview() = AudioPathPreview(null)
