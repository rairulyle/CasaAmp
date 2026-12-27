package com.skullpluggery.casaamp.ui.common

import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

/* Six of these, the most a list has, fit between the library's chip and the screen's bottom margin. */
private val choiceHeight = 36.dp
private val checkSize = 18.dp

private val menuKeys = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape,
)

/* A library holds albums by release and by the day they were added, so there "newest" says which. */
@StringRes
internal fun labelOf(section: SortSection, order: SortOrder): Int = when (order) {
    SortOrder.NEWEST_FIRST -> if (section == SortSection.LIBRARY_ALBUMS) R.string.sort_newest_release else R.string.sort_newest_first
    SortOrder.OLDEST_FIRST -> R.string.sort_oldest_first
    SortOrder.NAME_A_TO_Z -> R.string.sort_name_a_to_z
    SortOrder.NAME_Z_TO_A -> R.string.sort_name_z_to_a
    SortOrder.RECENTLY_ADDED -> R.string.sort_recently_added
    SortOrder.MOST_PLAYED -> R.string.sort_most_played
    SortOrder.RECENTLY_PLAYED -> R.string.sort_recently_played
    SortOrder.ARTIST -> R.string.sort_artist
    SortOrder.MOST_POPULAR -> R.string.sort_most_popular
}

/* A list's order: a chip naming the current one, which drops the choices under it. */
@Composable
fun SortControl(sort: SortChoice, onChoose: (SortOrder) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var covered by remember { mutableStateOf(false) }
    val current = stringResource(labelOf(sort.section, sort.order))
    val description = stringResource(R.string.sort_by, current)
    Box(modifier = modifier) {
        CasaPill(
            text = current,
            onClick = { open = true },
            endIcon = Icons.Rounded.ExpandMore,
            /* Its focus ring would show around the menu's corners. */
            modifier = Modifier.semantics { contentDescription = description }.alpha(if (open && covered) 0f else 1f),
        )
        if (open) {
            SortPopup(onCovers = { covered = it }, onClose = { open = false }) {
                SortMenu(sort) {
                    open = false
                    onChoose(it)
                }
            }
        }
    }
}

/* A window of its own, over the page: the chip keeps its focus under it. Keys that are not the menu's (the media and
   search keys) go to the activity, which would not see them otherwise. */
@Composable
private fun SortPopup(onCovers: (Boolean) -> Unit, onClose: () -> Unit, menu: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val position = remember(density) { UnderAnchor(density, onCovers) }
    Popup(popupPositionProvider = position, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        Box(modifier = Modifier.onPreviewKeyEvent { it.key !in menuKeys && activity?.dispatchKeyEvent(it.nativeKeyEvent) == true }) { menu() }
    }
}

private class UnderAnchor(density: Density, private val onCovers: (Boolean) -> Unit) : PopupPositionProvider {
    private val gap = with(density) { CasaSpace.small.roundToPx() }
    private val margin = with(density) { IntOffset(CasaSpace.edgeHorizontal.roundToPx(), CasaSpace.edgeVertical.roundToPx()) }

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        menuPosition(anchorBounds, windowSize, popupContentSize, gap, margin).also { onCovers(it.y < anchorBounds.bottom) }
}

/* Under the anchor with their right edges in line, moved only as far as the screen's margins ask: near the bottom the
   menu covers the anchor, whose choice it shows ticked. */
internal fun menuPosition(anchor: IntRect, window: IntSize, menu: IntSize, gap: Int, margin: IntOffset) = IntOffset(
    x = (anchor.right - menu.width).coerceAtMost(window.width - margin.x - menu.width).coerceAtLeast(margin.x),
    y = (anchor.bottom + gap).coerceAtMost(window.height - margin.y - menu.height).coerceAtLeast(margin.y),
)

@Composable
private fun SortMenu(sort: SortChoice, onChoose: (SortOrder) -> Unit) {
    val currentFocus = remember { FocusRequester() }
    InitialFocusEffect { currentFocus.tryRequestFocus() }
    Column(
        modifier = Modifier
            .background(CasaTheme.colors.surface, CasaTheme.shapes.card)
            .border(CasaSpace.hairline, CasaTheme.colors.outline, CasaTheme.shapes.card)
            .padding(CasaSpace.small)
            .width(IntrinsicSize.Max),
    ) {
        sort.options.forEach { order ->
            val chosen = order == sort.order
            Surface(
                onClick = { onChoose(order) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(choiceHeight)
                    .then(if (chosen) Modifier.focusRequester(currentFocus) else Modifier)
                    .semantics { selected = chosen },
                shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
                colors = CasaFocus.colors(container = if (chosen) CasaTheme.colors.fill else Color.Transparent),
                border = CasaFocus.border(CasaTheme.shapes.card),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            ) {
                Row(
                    modifier = Modifier.height(choiceHeight).padding(start = CasaSpace.control, end = CasaSpace.large),
                    horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(checkSize).alpha(if (chosen) 1f else 0f),
                    )
                    Text(text = stringResource(labelOf(sort.section, order)), style = CasaType.body, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SortPreview(content: @Composable () -> Unit) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SortChipPreview() = SortPreview { SortControl(SortChoice(SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST), onChoose = {}) }

@Preview(device = "id:tv_1080p")
@Composable
private fun SortMenuPreview() = SortPreview { SortMenu(SortChoice(SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST), onChoose = {}) }
