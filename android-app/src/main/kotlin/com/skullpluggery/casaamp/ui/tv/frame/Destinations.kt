package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.overArtCurrent
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private class Place(val item: BarItem, val destination: Destination, val icon: ImageVector, @StringRes val label: Int)

private val places = listOf(
    Place(BarItem.Home, Destination.Home, Icons.Rounded.Home, R.string.nav_home),
    Place(BarItem.Search, Destination.Search, Icons.Rounded.Search, R.string.nav_search),
    Place(BarItem.Library, Destination.Library, Icons.Rounded.LibraryMusic, R.string.nav_library),
    Place(BarItem.Stats, Destination.Stats, Icons.Rounded.BarChart, R.string.nav_stats),
)

@StringRes
internal fun titleOf(section: Destination): Int = places.firstOrNull { it.destination == section }?.label ?: R.string.nav_settings

internal val DestinationGap = CasaSpace.small / 2
private val iconSize = 24.dp
internal val DestinationWidth = 72.dp
private val itemShape = RoundedCornerShape(compactCorner)
private val iconMargin = CasaSpace.small / 4

/* A destination, high enough for its icon and its name at every size of the font. */
internal fun destinationHeight(layout: WindowLayout): Dp =
    maxOf(BarItemHeight, iconSize + iconMargin * 2 + layout.lineOf(CasaType.caption) + CasaSpace.small)

/* Beside the compact player each has the same width, more with a large font as far as the window holds that; a name too long
   for it is cut. */
internal fun destinationWidth(layout: WindowLayout): Dp {
    val beside = if (layout.bars == BarArrangement.ONE_AT_TOP) BarItemHeight * 2 + besideBar * 2 else 0.dp
    val room = layout.width - layout.edges.start - layout.edges.end - beside - MiniPlayerWidth - barInset * 3 - DestinationGap * (places.size - 1)
    return (DestinationWidth * layout.textGrowth).coerceAtMost(room / places.size)
}

/* The destinations, in either arrangement of the bars: an icon over its name, and a mark behind the current one that moves
   to the next. They stand on their bar and have no backing of their own. In a bar of their own they share its width. */
@Composable
fun Destinations(section: Destination, items: List<BarItem>, onPress: (BarItem) -> Unit, wiring: (BarItem) -> Modifier, modifier: Modifier = Modifier) {
    val layout = LocalWindowLayout.current
    val shares = layout.bars == BarArrangement.TWO_AT_BOTTOM
    val mark = remember { CurrentMark() }
    val current = places.firstOrNull { it.destination == section }?.item
    val motion = LocalEffects.current.motion
    val place = mark.places[current]
    LaunchedEffect(current, place, motion) { mark.goTo(current, place, motion) }
    val color = CasaTheme.colors.overArtCurrent
    Row(modifier = modifier.drawBehind { mark.draw(this, color) }, horizontalArrangement = Arrangement.spacedBy(DestinationGap)) {
        places.filter { it.item in items }.forEach { place ->
            DestinationItem(
                place = place,
                current = place.item == current,
                onClick = { onPress(place.item) },
                modifier = Modifier
                    .onPlaced { mark.places[place.item] = it.boundsInParent() }
                    .then(if (shares) Modifier.weight(1f) else Modifier.width(destinationWidth(layout)))
                    .height(destinationHeight(layout))
                    .then(wiring(place.item)),
            )
        }
    }
}

@Composable
private fun DestinationItem(place: Place, current: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val label = stringResource(place.label)
    CasaSurface(
        onClick = onClick,
        modifier = modifier.semantics {
            selected = current
            contentDescription = label
        },
        shape = ClickableSurfaceDefaults.shape(itemShape),
        colors = CasaFocus.overArt(resting = Color.Transparent),
        border = CasaFocus.border(itemShape),
        scale = CasaFocus.still,
    ) {
        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(imageVector = place.icon, contentDescription = null, modifier = Modifier.padding(vertical = iconMargin).size(iconSize))
            Text(text = label, style = CasaType.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* Where the mark is on its way between two destinations, in the row's own pixels. None where no destination is current. */
@Stable
private class CurrentMark {
    val places = mutableStateMapOf<BarItem, Rect>()
    private val start = Animatable(0f)
    private val end = Animatable(0f)
    private var row by mutableStateOf<Rect?>(null)
    private var marked: BarItem? = null

    suspend fun goTo(item: BarItem?, place: Rect?, motion: Boolean) {
        val moves = motion && marked != null && item != null && item != marked
        marked = item
        row = place
        if (place == null) return
        if (!moves) {
            start.snapTo(place.left)
            end.snapTo(place.right)
            return
        }
        val onward = place.left > start.value
        coroutineScope {
            launch { start.animateTo(place.left, if (onward) CasaMotion.markTrails() else CasaMotion.markLeads()) }
            launch { end.animateTo(place.right, if (onward) CasaMotion.markLeads() else CasaMotion.markTrails()) }
        }
    }

    fun draw(scope: DrawScope, color: Color) {
        val at = row ?: return
        with(scope) { drawRoundRect(color, Offset(start.value, at.top), Size(end.value - start.value, at.height), CornerRadius(compactCorner.toPx())) }
    }
}
