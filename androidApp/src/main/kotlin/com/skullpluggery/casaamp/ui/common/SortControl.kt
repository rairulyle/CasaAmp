package com.skullpluggery.casaamp.ui.common

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.skullpluggery.casaamp.core.library.SortChoice
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus

private const val FOCUS_TRIES = 5

/* On a page that scrolls to whole rows, its own rule would also move the choices when they do not fit. */
@OptIn(ExperimentalFoundationApi::class)
private val plainScrolling = object : BringIntoViewSpec {}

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

/* A list's order: a pill naming the current one, which opens the choices over it, with focus on the current
   one. Choosing one or Back closes them and puts focus back on the pill; focus leaving them closes them too. The
   pill stays under the choices, so focus always has a node to move to and from, never left behind with a node
   that went away. Left and Right move only between the choices, never onto the hidden pill. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SortControl(
    sort: SortChoice,
    onChoose: (SortOrder) -> Unit,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var hadFocus by remember { mutableStateOf(false) }
    val pillFocus = remember { FocusRequester() }
    val choiceFocus = remember(sort.options) { sort.options.associateWith { FocusRequester() } }
    val close = {
        pillFocus.tryRequestFocus()
        onOpenChange(false)
    }
    /* Just after the choices are composed a request can fail while the page is still scrolling the row into view. */
    LaunchedEffect(open) {
        if (open) {
            repeat(FOCUS_TRIES) {
                if (choiceFocus.getValue(sort.order).tryRequestFocus()) return@LaunchedEffect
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
            text = stringResource(labelOf(sort.section, sort.order)),
            onClick = { onOpenChange(true) },
            icon = Icons.AutoMirrored.Rounded.Sort,
            modifier = Modifier.focusRequester(pillFocus).alpha(if (open) 0f else 1f),
        )
        if (open) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides plainScrolling) {
                Row(
                    modifier = Modifier
                        .background(CasaTheme.colors.fill, CasaTheme.shapes.pill)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = CasaSpace.small),
                    horizontalArrangement = Arrangement.spacedBy(CasaSpace.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sort.options.forEachIndexed { index, order ->
                        val chosen = order == sort.order
                        val focus = choiceFocus.getValue(order)
                        CasaPill(
                            text = stringResource(labelOf(sort.section, order)),
                            onClick = {
                                onChoose(order)
                                close()
                            },
                            icon = if (chosen) Icons.Rounded.Check else null,
                            selected = chosen,
                            modifier = Modifier
                                .focusRequester(focus)
                                .focusProperties {
                                    left = sort.options.getOrNull(index - 1)?.let(choiceFocus::getValue) ?: FocusRequester.Cancel
                                    right = sort.options.getOrNull(index + 1)?.let(choiceFocus::getValue) ?: FocusRequester.Cancel
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SortControlPreview(open: Boolean, section: SortSection) {
    CasaAmpTheme {
        Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) {
            SortControl(
                sort = SortChoice(section, section.default),
                onChoose = {},
                open = open,
                onOpenChange = {},
                modifier = Modifier.padding(top = CasaSpace.large),
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SortControlClosedPreview() = SortControlPreview(open = false, SortSection.ARTIST_ALBUMS)

@Preview(device = "id:tv_1080p")
@Composable
private fun SortControlReleasesPreview() = SortControlPreview(open = true, SortSection.ARTIST_ALBUMS)

@Preview(device = "id:tv_1080p")
@Composable
private fun SortControlLibraryAlbumsPreview() = SortControlPreview(open = true, SortSection.LIBRARY_ALBUMS)
