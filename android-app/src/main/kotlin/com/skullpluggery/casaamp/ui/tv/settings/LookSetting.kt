package com.skullpluggery.casaamp.ui.tv.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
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
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.ComingBeside
import com.skullpluggery.casaamp.ui.common.ComingRow
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.LocalOpens
import com.skullpluggery.casaamp.ui.common.LocalShownWhole
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.closesOnFocusChange
import com.skullpluggery.casaamp.ui.common.confirmKeys
import com.skullpluggery.casaamp.ui.common.focusMoves
import com.skullpluggery.casaamp.ui.common.ignoresPressFromBefore
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.common.whileOpens

private val iconSize = 24.dp

/* Under the row's label: past its icon, less the list's own margin. */
private val optionIndent = CasaSpace.medium + iconSize + CasaSpace.medium - CasaSpace.small

/* What a choice is called and, where there is more than one to choose from, how it differs. */
internal class LookWords(@StringRes val name: Int, @StringRes val description: Int? = null)

internal val ColorSource.words: LookWords
    get() = when (this) {
        ColorSource.DYNAMIC -> LookWords(R.string.colours_dynamic, R.string.colours_dynamic_description)
        ColorSource.OLED_BLACK -> LookWords(R.string.colours_oled_black, R.string.colours_oled_black_description)
    }

internal val HomeLook.words: LookWords
    get() = when (this) {
        HomeLook.STANDARD -> LookWords(R.string.look_standard)
    }

internal val NowPlayingLook.words: LookWords
    get() = when (this) {
        NowPlayingLook.COVER -> LookWords(R.string.look_cover, R.string.look_cover_description)
        NowPlayingLook.VINYL -> LookWords(R.string.look_vinyl, R.string.look_vinyl_description)
    }

internal val LyricsLook.words: LookWords
    get() = when (this) {
        LyricsLook.CLASSIC -> LookWords(R.string.lyrics_classic, R.string.lyrics_classic_description)
        LyricsLook.CASCADE -> LookWords(R.string.lyrics_cascade, R.string.lyrics_cascade_description)
        LyricsLook.SPOTLIGHT -> LookWords(R.string.lyrics_spotlight, R.string.lyrics_spotlight_description)
        LyricsLook.BOUNCE -> LookWords(R.string.lyrics_bounce, R.string.lyrics_bounce_description)
    }

internal val LibraryLook.words: LookWords
    get() = when (this) {
        LibraryLook.STANDARD -> LookWords(R.string.look_standard)
    }

internal val StreamFormat.words: LookWords
    get() = when (this) {
        StreamFormat.LOSSLESS -> LookWords(R.string.stream_format_lossless, R.string.stream_format_lossless_description)
        StreamFormat.AUTOMATIC -> LookWords(R.string.stream_format_automatic, R.string.stream_format_automatic_description)
        StreamFormat.OPUS -> LookWords(R.string.stream_format_opus, R.string.stream_format_opus_description)
        StreamFormat.FLAC -> LookWords(R.string.stream_format_flac, R.string.stream_format_flac_description)
        StreamFormat.PCM -> LookWords(R.string.stream_format_pcm, R.string.stream_format_pcm_description)
    }

internal val ControlsStay.words: LookWords
    get() = when (this) {
        ControlsStay.SECONDS_3 -> LookWords(R.string.settings_hide_buttons_3)
        ControlsStay.SECONDS_10 -> LookWords(R.string.settings_hide_buttons_10)
        ControlsStay.SECONDS_30 -> LookWords(R.string.settings_hide_buttons_30)
        ControlsStay.ALWAYS -> LookWords(R.string.settings_hide_buttons_never)
    }

/* Focus on any of the choices shows all of them, or that one where they are higher than `most`, clear of the settings' lower
   edge, where a row that is cut fades out. */
private data class ShownWholeElement(val below: Float, val most: Float) : ModifierNodeElement<ShownWholeNode>() {
    override fun create() = ShownWholeNode(below, most)

    override fun update(node: ShownWholeNode) {
        node.below = below
        node.most = most
    }
}

private class ShownWholeNode(var below: Float, var most: Float) : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) = bringIntoView {
        val choices = requireLayoutCoordinates()
        val whole = Rect(0f, 0f, choices.size.width.toFloat(), choices.size.height + below)
        if (whole.height <= most) whole else boundsProvider()?.translate(choices.localPositionOf(childCoordinates))?.let { it.copy(bottom = it.bottom + below) }
    }
}

/* With a single choice there is nothing to open: the row then only shows it, as Version does. */
@Composable
internal fun <T : Any> LookSetting(
    icon: AppIcon,
    label: String,
    looks: List<T>,
    current: T,
    words: (T) -> LookWords,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    tip: String? = null,
    initiallyOpen: Boolean = false,
) {
    if (looks.size == 1) {
        SettingRow(icon = icon, label = label, detail = stringResource(words(current).name), onClick = {}, modifier = modifier)
        return
    }
    val currentFocus = remember { FocusRequester() }
    SettingChoices(icon, label, currentFocus, modifier, detail = stringResource(words(current).name), note = tip?.let { RowNote(it) }, initiallyOpen = initiallyOpen) {
        looks.forEach { look ->
            LookOption(
                words = words(look),
                current = look == current,
                onClick = { onChoose(look) },
                modifier = if (look == current) Modifier.focusRequester(currentFocus) else Modifier,
            )
        }
    }
}

private val choiceKeys = focusMoves.filterValues { it == FocusDirection.Down || it == FocusDirection.Up }

/* A row that opens a list under it, on `firstFocus`. The list is given what closes it, back on the row. Until the list has
   the focus, a frame or two after the press, the keys are already meant for it: `early` keeps them and is null once it has.
   `instead` is what a press does while there is nothing to choose from: the row stays the same one, so it keeps its focus. */
@Composable
internal fun SettingChoices(
    icon: AppIcon,
    label: String,
    firstFocus: FocusRequester,
    modifier: Modifier = Modifier,
    detail: String? = null,
    note: RowNote? = null,
    initiallyOpen: Boolean = false,
    instead: (() -> Unit)? = null,
    choices: @Composable (close: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(initiallyOpen) }
    val rowFocus = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    var early by remember { mutableStateOf<List<FocusDirection>?>(null) }
    val focusManager = LocalFocusManager.current
    val most = LocalShownWhole.current
    val shownWhole = with(LocalDensity.current) { ShownWholeElement(below = ExpandableRowHeight.toPx(), most = most.toPx()) }
    LaunchedEffect(open) {
        if (open) {
            firstFocus.tryRequestFocus()
            while (!early.isNullOrEmpty()) {
                withFrameNanos {}
                early?.let { keys ->
                    early = keys.drop(1)
                    focusManager.moveFocus(keys.first().whileOpens(true))
                }
            }
        }
        early = null
    }
    val close = {
        rowFocus.tryRequestFocus()
        open = false
    }
    BackHandler(enabled = open, onBack = close)
    Column(
        modifier = modifier
            .onFocusChanged {
                if (closesOnFocusChange(hadFocus, it.hasFocus)) open = false
                hadFocus = it.hasFocus
            }
            .onPreviewKeyEvent { event ->
                val keys = early ?: return@onPreviewKeyEvent false
                val direction = choiceKeys[event.key]
                if (direction != null && event.type == KeyEventType.KeyDown) early = keys + direction
                direction != null || event.key in confirmKeys
            }
            .focusGroup(),
    ) {
        SettingRow(
            icon = icon,
            label = label,
            detail = detail,
            note = note,
            onClick = instead ?: {
                early = emptyList<FocusDirection>().takeUnless { open }
                open = !open
            },
            modifier = Modifier.focusRequester(rowFocus),
            end = { Box { ComingBeside(visible = instead == null) { OpensInPlace(open) } } },
        )
        ComingRow(visible = open) {
            Column(modifier = Modifier.ignoresPressFromBefore().downWhileOpens().then(shownWhole).padding(CasaSpace.small), verticalArrangement = Arrangement.spacedBy(CasaSpace.small)) {
                choices(close)
            }
        }
    }
}

@Composable
private fun Modifier.downWhileOpens(): Modifier {
    if (!LocalOpens.current) return this
    val focusManager = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && focusManager.moveFocus(FocusDirection.Down.whileOpens(true))
    }
}

@Composable
private fun LookOption(words: LookWords, current: Boolean, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (current) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "look")
    CasaSurface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = Color.Transparent),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = CasaFocus.wideScale,
    ) {
        Row(
            modifier = Modifier.heightIn(min = TouchTarget).padding(start = optionIndent, top = CasaSpace.control, end = CasaSpace.small, bottom = CasaSpace.control),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(words.name), style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                words.description?.let {
                    Text(
                        text = stringResource(it),
                        style = CasaType.small,
                        color = CasaTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CasaIcon(
                icon = AppIcons.Check,
                contentDescription = if (current) stringResource(R.string.settings_look_current) else null,
                tint = if (focused) CasaTheme.colors.text else CasaTheme.colors.accent,
                modifier = Modifier.size(iconSize).alpha(lit),
            )
        }
    }
}

@Composable
private fun LookSettingPreview(current: NowPlayingLook, open: Boolean) {
    CasaThemePreview(Themes.dynamic) {
        CasaAmpTheme {
            Column(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
                SettingRowGroup(modifier = Modifier.width(previewWidth)) {
                    LookSetting(
                        icon = Setting.NowPlayingLook.icon,
                        label = stringResource(Setting.NowPlayingLook.label),
                        looks = NowPlayingLook.entries,
                        current = current,
                        words = { it.words },
                        onChoose = {},
                        initiallyOpen = open,
                    )
                }
            }
        }
    }
}

private val previewWidth = 536.dp

@Preview(device = "id:tv_1080p")
@Composable
private fun LookSettingClosedPreview() = LookSettingPreview(NowPlayingLook.COVER, open = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun LookSettingOpenPreview() = LookSettingPreview(NowPlayingLook.VINYL, open = true)
