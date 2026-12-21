package com.skullpluggery.casaamp.ui.tv.item

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.AlbumSort
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.closesOnFocusChange
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val FOCUS_TRIES = 5

/* Left and Right move only between the choices: the hidden pill under them must never take focus. */
private val choices = AlbumSort.entries

@StringRes
internal fun labelOf(sort: AlbumSort): Int = when (sort) {
    AlbumSort.NEWEST_FIRST -> R.string.album_sort_newest_first
    AlbumSort.OLDEST_FIRST -> R.string.album_sort_oldest_first
    AlbumSort.NAME_A_TO_Z -> R.string.album_sort_name_a_to_z
    AlbumSort.NAME_Z_TO_A -> R.string.album_sort_name_z_to_a
}

/* The releases' order: a pill naming the current one, which opens the choices over it, with focus on the current
   one. Choosing one or Back closes them and puts focus back on the pill; focus leaving them closes them too. The
   pill stays under the choices, so focus always has a node to move to and from, never left behind with a node
   that went away. */
@Composable
fun ReleaseSort(
    current: AlbumSort,
    onChoose: (AlbumSort) -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hadFocus by remember { mutableStateOf(false) }
    val pillFocus = remember { FocusRequester() }
    val choiceFocus = remember { choices.associateWith { FocusRequester() } }
    val close = {
        pillFocus.tryRequestFocus()
        onOpenChange(false)
    }
    /* Just after the choices are composed a request can fail while the page is still scrolling the row into view. */
    LaunchedEffect(open) {
        if (open) {
            repeat(FOCUS_TRIES) {
                if (choiceFocus.getValue(current).tryRequestFocus()) return@LaunchedEffect
                withFrameNanos { }
            }
        }
    }
    BackHandler(enabled = open, onBack = close)
    Box(
        modifier = modifier
            .onFocusChanged {
                if (open && closesOnFocusChange(hadFocus, it.hasFocus)) onOpenChange(false)
                hadFocus = it.hasFocus
            }
            .focusGroup(),
    ) {
        CasaPill(
            text = stringResource(labelOf(current)),
            onClick = { onOpenChange(true) },
            icon = Icons.AutoMirrored.Rounded.Sort,
            modifier = Modifier.focusRequester(pillFocus).alpha(if (open) 0f else 1f),
        )
        if (open) {
            Row(
                modifier = Modifier.background(CasaTheme.colors.fill, CasaTheme.shapes.pill).padding(horizontal = CasaSpace.small),
                horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                choices.forEachIndexed { index, sort ->
                    val chosen = sort == current
                    val focus = choiceFocus.getValue(sort)
                    CasaPill(
                        text = stringResource(labelOf(sort)),
                        onClick = {
                            onChoose(sort)
                            close()
                        },
                        icon = if (chosen) Icons.Rounded.Check else null,
                        selected = chosen,
                        modifier = Modifier
                            .focusRequester(focus)
                            .focusProperties {
                                left = choices.getOrNull(index - 1)?.let(choiceFocus::getValue) ?: FocusRequester.Cancel
                                right = choices.getOrNull(index + 1)?.let(choiceFocus::getValue) ?: FocusRequester.Cancel
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseSortPreview(open: Boolean) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            ReleaseSort(current = AlbumSort.NEWEST_FIRST, onChoose = {}, open = open, onOpenChange = {}, modifier = Modifier.padding(top = CasaSpace.large))
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ReleaseSortClosedPreview() = ReleaseSortPreview(open = false)

@Preview(device = "id:tv_1080p")
@Composable
private fun ReleaseSortOpenPreview() = ReleaseSortPreview(open = true)
