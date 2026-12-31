package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.AudioPath
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.MAX_STARS
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.PlayingTrack
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.image.ArtSize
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
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.QualityBadge
import com.skullpluggery.casaamp.theme.ThemedBackdrop
import com.skullpluggery.casaamp.ui.common.AnchoredMenu
import com.skullpluggery.casaamp.ui.common.Artwork
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.ChangingText
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ComingRows
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.MenuRow
import com.skullpluggery.casaamp.ui.common.PathChange
import com.skullpluggery.casaamp.ui.common.PathFixAction
import com.skullpluggery.casaamp.ui.common.PathSheet
import com.skullpluggery.casaamp.ui.common.PathSummary
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.QualityClass
import com.skullpluggery.casaamp.ui.common.ScrollOnlyAsNeeded
import com.skullpluggery.casaamp.ui.common.focusedByKeysOnly
import com.skullpluggery.casaamp.ui.common.lastOf
import com.skullpluggery.casaamp.ui.common.pathSheetOf
import com.skullpluggery.casaamp.ui.common.rememberStrings
import com.skullpluggery.casaamp.ui.common.shortNumber
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.focusRing
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.tierLabel
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.tv.settings.OpensScreen
import com.skullpluggery.casaamp.ui.tv.settings.SettingRow
import com.skullpluggery.casaamp.ui.tv.settings.SettingRowGroup
import kotlinx.coroutines.launch

private val headerArtSize = 56.dp
private val verdictStarSize = 30.dp
private val changeStarSize = 18.dp
private const val HALF_STAR = 0.5
private const val KEY_SCROLL_FRACTION = 0.6f
private val cardGap = CasaSpace.control

@Composable
fun AudioPathPanel(
    visible: Boolean,
    playing: PlayingTrack?,
    fixes: Map<NotBitPerfectReason, PathFix>,
    message: PlaybackMessage?,
    onFix: (PathFix) -> Unit,
    onClose: () -> Unit,
) {
    AppPanel(visible = visible, title = stringResource(R.string.audio_path_title), message = message, onClose = onClose) {
        val path = playing?.path?.path
        val shown = lastOf(playing?.takeIf { path != null })
        PanelState(path != null) { there, inFront ->
            val first = remember { FocusRequester() }
            LaunchedEffect(inFront, visible) { if (inFront && visible) first.tryRequestFocus() }
            val shownPath = shown?.path?.path
            if (there && shownPath != null) {
                val strings = rememberStrings()
                val sheet = remember(shownPath, fixes, strings) { pathSheetOf(shownPath, strings, fixes) }
                PathContent(shown.track, sheet, first, visible, onFix)
            } else {
                PanelMessage(text = stringResource(R.string.audio_path_nothing), focus = first)
            }
        }
    }
}

/* Moves only what is out of view. The header takes no focus, so it comes along with the card under it, which starts at `firstCard`. */
@OptIn(ExperimentalFoundationApi::class)
private class HeaderComesAlong(margin: Float, private val scroll: ScrollState, private val firstCard: () -> Float) : BringIntoViewSpec {
    private val needed = ScrollOnlyAsNeeded(margin)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (scroll.value + offset <= firstCard() + 1f) -scroll.value.toFloat() else needed.calculateScrollDistance(offset, size, containerSize)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ColumnScope.PathContent(track: NowPlaying, sheet: PathSheet, first: FocusRequester, visible: Boolean, onFix: (PathFix) -> Unit) {
    val scroll = rememberScrollState()
    /* A new path can drop the card that held focus (the changes, a step); focus then goes back to the top. */
    var focusInside by remember { mutableStateOf(false) }
    val heldWhenChanged = remember(sheet) { focusInside }
    LaunchedEffect(sheet) { if (visible && heldWhenChanged && !focusInside) first.tryRequestFocus() }
    var headerHeight by remember { mutableIntStateOf(0) }
    val scrolling = with(LocalDensity.current) {
        remember(this, scroll) { HeaderComesAlong(fadeLength.toPx(), scroll) { headerHeight + (CasaSpace.small + cardGap).toPx() } }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .onFocusChanged { focusInside = it.hasFocus }
                .fillMaxWidth()
                .fadingEdges(top = scroll.canScrollBackward, bottom = scroll.canScrollForward)
                .verticalScroll(scroll)
                .padding(CasaSpace.small),
        ) {
            TrackHeader(track, Modifier.onSizeChanged { headerHeight = it.height })
            SettingRowGroup(Modifier.padding(top = cardGap).staysShown().focusRequester(first).readByKeys(scroll).fillMaxWidth()) { Summary(sheet.summary) }
            val changes = lastOf(sheet.changes.ifEmpty { null }).orEmpty()
            ComingRow(visible = sheet.changes.isNotEmpty(), modifier = Modifier.staysShown(), gap = cardGap) {
                val fixable = changes.any { it.fix != null }
                TitledCard(stringResource(R.string.audio_path_changes), if (fixable) Modifier else Modifier.readByKeys(scroll)) { Changes(changes, onFix) }
            }
            ComingRows(sheet.cards, key = { it.title }, gap = cardGap, rowModifier = { Modifier.staysShown() }) { card ->
                TitledCard(card.title, Modifier.readByKeys(scroll), end = { card.quality?.let { Quality(it) } }) {
                    FactGrid(card.facts, Modifier.padding(horizontal = CasaSpace.medium))
                }
            }
            val settings = lastOf(sheet.settings)
            ComingRow(visible = sheet.settings != null, modifier = Modifier.staysShown(), gap = cardGap) {
                settings?.let {
                    SettingRowGroup { SettingRow(icon = AppIcons.Sound, label = it.label, onClick = { onFix(it.fix) }, end = { OpensScreen() }) }
                }
            }
        }
    }
}

/* A card that is only read takes focus as a whole. One taller than the panel, as with a large font, goes on under Up and Down
   until its end, where these go on to the next. */
@Composable
private fun Modifier.readByKeys(scroll: ScrollState): Modifier {
    val scope = rememberCoroutineScope()
    val motion = LocalEffects.current.motion
    val margin = with(LocalDensity.current) { fadeLength.toPx() }
    var at by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    return this
        .onPlaced { at = it }
        .onKeyEvent { event ->
            val place = at?.takeIf { it.isAttached } ?: return@onKeyEvent false
            val seen = place.boundsInRoot()
            val top = place.positionInRoot().y
            val step = scroll.viewportSize * KEY_SCROLL_FRACTION
            val distance = when (event.key) {
                Key.DirectionDown -> (top + place.size.height - seen.bottom).takeIf { it >= 1f }?.let { minOf(it + margin, step) }
                Key.DirectionUp -> (seen.top - top).takeIf { it >= 1f }?.let { -minOf(it + margin, step) }
                else -> null
            } ?: return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) scope.launch { if (motion) scroll.animateScrollBy(distance) else scroll.scrollBy(distance) }
            true
        }
        .focusRing(CasaTheme.shapes.card, focusedScale = 1f)
        .focusedByKeysOnly()
        .focusable()
}

@Composable
private fun TrackHeader(track: NowPlaying, modifier: Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = PanelIndent - CasaSpace.small),
        horizontalArrangement = Arrangement.spacedBy(CasaSpace.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = track.artUrl(ArtSize.S256), missing = track.placeholder, modifier = Modifier.size(headerArtSize), shape = CasaTheme.shapes.thumb)
        Column(modifier = Modifier.weight(1f)) {
            ChangingText(text = track.title, style = CasaType.rowTitle, color = CasaTheme.colors.text, maxLines = 2)
            val artist = lastOf(track.artist.ifBlank { null })
            ComingRow(visible = track.artist.isNotBlank()) {
                ChangingText(text = artist.orEmpty(), style = CasaType.caption, color = CasaTheme.colors.textSecondary, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Summary(summary: PathSummary) {
    Column(modifier = Modifier.padding(CasaSpace.medium)) {
        if (summary.stars != null || summary.quality != null) {
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = CasaSpace.small),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                summary.stars?.let { stars ->
                    val description = stringResource(R.string.audio_verdict_stars, shortNumber(stars), MAX_STARS, summary.rating.orEmpty())
                    Stars(filled = stars, modifier = Modifier.offset(x = -verdictStarSize / 12).clearAndSetSemantics { contentDescription = description })
                }
                summary.quality?.let { Quality(it) }
            }
        }
        ChangingText(text = summary.headline, style = CasaType.screenTitle, color = CasaTheme.colors.text)
        ChangingText(text = summary.why, style = CasaType.body, color = CasaTheme.colors.textSecondary, modifier = Modifier.padding(top = CasaSpace.small / 2))
        FactGrid(summary.facts)
    }
}

/* The icon keeps a twelfth of its size free at each side, which would set the row off from the text under it. */
@Composable
private fun Stars(filled: Double, modifier: Modifier) {
    val lit by animateFloatAsState(filled.toFloat(), if (LocalEffects.current.motion) CasaMotion.pageFades else snap(), label = "stars")
    Row(modifier = modifier) {
        repeat(MAX_STARS) { index -> RatingStar(fill = (lit - index).coerceIn(0f, 1f)) }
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
    CasaIcon(icon = AppIcons.Star, contentDescription = null, tint = color, modifier = modifier.size(size))

@Composable
private fun Quality(quality: QualityClass) = when (quality) {
    is QualityClass.Badge -> QualityBadge(tier = quality.tier, label = stringResource(tierLabel(quality.tier)))
    is QualityClass.Word -> Text(text = quality.text, style = CasaType.body, color = CasaTheme.colors.textSecondary)
}

/* The rows reach further than their words, for their focus. */
@Composable
private fun Changes(changes: List<PathChange>, onFix: (PathFix) -> Unit) {
    Column(modifier = Modifier.padding(start = CasaSpace.small, end = CasaSpace.small, top = CasaSpace.small / 2)) {
        val someFixable = changes.any { it.fix != null }
        ComingRows(changes, key = { it.kind }, gap = CasaSpace.small / 2) { change ->
            Column {
                val room = if (LocalWindowLayout.current.television || change.fix == null) CasaSpace.small / 2 else CasaSpace.control
                val row = Modifier.padding(horizontal = CasaSpace.small, vertical = room)
                val color = when {
                    change == changes.first() -> CasaTheme.colors.text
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
        if (shown) CasaIcon(AppIcons.Expand, contentDescription = null, tint = CasaTheme.colors.textSecondary)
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
        AnchoredMenu(open, onClose = { open = false }) {
            val first = remember { FocusRequester() }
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

@Composable
private fun StarsLost(cost: Double, color: Color) {
    val description = stringResource(R.string.audio_stars_lost, shortNumber(cost), MAX_STARS)
    Row(modifier = Modifier.clearAndSetSemantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
        Text(text = "\u2212" + if (cost == HALF_STAR) "\u00BD" else shortNumber(cost), style = CasaType.body, color = color)
        Star(changeStarSize, color)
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

private val previewSpeaker = Player("living", name = "Living Room", outputProtocols = listOf(OutputProtocol("a", "AirPlay")), activeOutputProtocol = "a")

private val previewFixes = mapOf<NotBitPerfectReason, PathFix>(
    NotBitPerfectReason.Normalisation to PathFix.Server(ServerSetting.NORMALISATION, "living", "Living Room", allowed = true),
)

private fun previewDevice(output: OutputFormat?, volume: Int = 100) = LocalStage(StreamQualityInfo("FLAC", 44100, 16), output, volume, muted = false)

@Composable
private fun AudioPathPreview(path: AudioPath?) {
    val playing = path?.let { PlayingTrack(PlayingNow(previewNowPlaying, null), PlayingPath(PlayingStream(previewStream(cd), "living", "living", "living"), null, it)) }
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Box(modifier = Modifier.fillMaxSize()) {
                ThemedBackdrop()
                AudioPathPanel(visible = true, playing = playing, fixes = previewFixes, message = null, onFix = {}, onClose = {})
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPathBitPerfectPreview() = AudioPathPreview(
    audioPathOf(previewStream(cd), "living", "living", null, previewNames),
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
