package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.SurfaceKind
import com.skullpluggery.casaamp.theme.ThemedSurface
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination

val RailCollapsedWidth = 96.dp
private val railStart = CasaSpace.large
private val railIconSize = 24.dp

private class RailItem(val destination: Destination, val icon: ImageVector, @StringRes val label: Int)

private val topItems = listOf(
    RailItem(Destination.Home, Icons.Rounded.Home, R.string.nav_home),
    RailItem(Destination.Search, Icons.Rounded.Search, R.string.nav_search),
    RailItem(Destination.Library, Icons.Rounded.LibraryMusic, R.string.nav_library),
)
private val bottomItems = listOf(RailItem(Destination.Settings, Icons.Rounded.Settings, R.string.nav_settings))

@Composable
fun SideRail(
    current: Destination,
    onNavigate: (Destination) -> Unit,
    selectedFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var railWidth by remember { mutableIntStateOf(0) }
    Box(modifier = modifier.fillMaxHeight()) {
        AnimatedVisibility(visible = expanded, enter = fadeIn(), exit = fadeOut()) {
            val paneWidth = with(LocalDensity.current) { railWidth.toDp() } + railStart
            // Only beside the pane, reaching under its rounded corners: under the opaque pane it would be drawn for nothing.
            val corner = CasaTheme.spec.shapes.panelDp.dp
            Box(modifier = Modifier.fillMaxSize().padding(start = (paneWidth - corner).coerceAtLeast(0.dp)).background(CasaTheme.colors.scrim))
            val panel = CasaTheme.shapes.panel
            ThemedSurface(
                kind = SurfaceKind.PANEL,
                modifier = Modifier.fillMaxHeight().width(paneWidth),
                shape = panel.copy(topStart = panel.topEnd, topEnd = panel.topStart, bottomEnd = panel.bottomStart, bottomStart = panel.bottomEnd),
            ) {}
        }
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .onSizeChanged { railWidth = it.width }
                .onFocusChanged { expanded = it.hasFocus }
                .focusRestorer(selectedFocus)
                .focusGroup()
                .padding(start = railStart, top = CasaSpace.edgeVertical, bottom = CasaSpace.edgeVertical),
            verticalArrangement = Arrangement.spacedBy(CasaSpace.small),
        ) {
            val item: @Composable (RailItem) -> Unit = {
                RailEntry(
                    item = it,
                    selected = it.destination == current,
                    expanded = expanded,
                    onClick = { onNavigate(it.destination) },
                    focusRequester = selectedFocus.takeIf { _ -> it.destination == current },
                )
            }
            topItems.forEach { item(it) }
            Spacer(modifier = Modifier.weight(1f))
            bottomItems.forEach { item(it) }
        }
    }
}

@Composable
private fun RailEntry(
    item: RailItem,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val label = stringResource(item.label)
    Surface(
        onClick = onClick,
        modifier = focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier,
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.pill),
        colors = CasaFocus.colors(
            container = if (selected) CasaTheme.colors.fill else Color.Transparent,
            content = if (selected) CasaTheme.colors.text else CasaTheme.colors.textSecondary,
        ),
        border = CasaFocus.border(CasaTheme.shapes.pill),
        scale = CasaFocus.scale,
    ) {
        Row(modifier = Modifier.padding(CasaSpace.control), verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = item.icon, contentDescription = label.takeUnless { expanded }, modifier = Modifier.size(railIconSize))
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                Text(
                    text = label,
                    style = CasaType.body,
                    modifier = Modifier.padding(start = CasaSpace.control, end = CasaSpace.small),
                )
            }
        }
    }
}
