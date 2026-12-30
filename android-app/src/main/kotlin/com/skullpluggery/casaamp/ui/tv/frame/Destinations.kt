package com.skullpluggery.casaamp.ui.tv.frame

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.theme.AppIcon
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.LocalIconStroke
import com.skullpluggery.casaamp.theme.barMark
import com.skullpluggery.casaamp.ui.common.CasaIcon
import com.skullpluggery.casaamp.ui.common.CasaSurface
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private class Place(val item: BarItem, val destination: Destination, val icon: AppIcon, val currentIcon: AppIcon, @StringRes val label: Int)

private val places = listOf(
    Place(BarItem.Home, Destination.Home, AppIcons.Home, AppIcons.HomeSelected, R.string.nav_home),
    Place(BarItem.Search, Destination.Search, AppIcons.Search, AppIcons.SearchSelected, R.string.nav_search),
    Place(BarItem.Library, Destination.Library, AppIcons.Library, AppIcons.LibrarySelected, R.string.nav_library),
    Place(BarItem.Stats, Destination.Stats, AppIcons.Stats, AppIcons.StatsSelected, R.string.nav_stats),
)

@StringRes
internal fun titleOf(section: Destination): Int = places.firstOrNull { it.destination == section }?.label ?: R.string.nav_settings

internal val DestinationGap = CasaSpace.small / 2
private val iconSize = 24.dp
internal val DestinationWidth = 60.dp
private val destinationHeight = BarHeight - barInset * 2

/* Of all of them in the one bar, with what the bar leaves around them. */
internal val DestinationsWidth = DestinationWidth * places.size + DestinationGap * (places.size - 1) + barInset * 2

/* How strong the icon of a destination is that is not the current one. */
private const val UNLIT = 0.7f

/* For the owner's choice of the selected Search, by the debug build's switch (DebugPreferencesReceiver): the Linear glass
   with thicker lines in place of the Bold disc. */
internal var linearSearchSelected by mutableStateOf(false)
private const val SELECTED_LINE = 1.6f

/* The destinations, in either arrangement of the bars: an icon each, whose name is told to a screen reader, and a
   mark behind the current one that moves to the next. They stand on their bar and have no backing of their own. In a bar of
   their own they share its width. */
@Composable
fun Destinations(section: Destination, items: List<BarItem>, onPress: (BarItem) -> Unit, wiring: (BarItem) -> Modifier, modifier: Modifier = Modifier) {
    val layout = LocalWindowLayout.current
    val shares = layout.bars == BarArrangement.TWO_AT_BOTTOM
    val mark = remember { CurrentMark() }
    val current = places.firstOrNull { it.destination == section }?.item
    val motion = LocalEffects.current.motion
    val place = mark.places[current]
    LaunchedEffect(current, place, motion) { mark.goTo(current, place, motion) }
    val color = CasaTheme.colors.barMark
    Row(modifier = modifier.drawBehind { mark.draw(this, color) }, horizontalArrangement = Arrangement.spacedBy(DestinationGap)) {
        places.filter { it.item in items }.forEach { place ->
            DestinationItem(
                place = place,
                current = place.item == current,
                onClick = { onPress(place.item) },
                modifier = Modifier
                    .onPlaced { mark.places[place.item] = it.boundsInParent() }
                    .then(if (shares) Modifier.weight(1f) else Modifier.width(DestinationWidth))
                    .height(destinationHeight)
                    .then(wiring(place.item)),
            )
        }
    }
}

@Composable
private fun DestinationItem(place: Place, current: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val label = stringResource(place.label)
    val lit by animateFloatAsState(if (current) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "destination")
    CasaSurface(
        onClick = onClick,
        modifier = modifier.semantics {
            selected = current
            contentDescription = label
        },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = CasaFocus.overArt(resting = Color.Transparent),
        border = CasaFocus.border(CircleShape),
        scale = CasaFocus.still,
    ) {
        CasaIcon(place.icon, contentDescription = null, modifier = Modifier.align(Alignment.Center).size(iconSize).graphicsLayer { alpha = UNLIT * (1f - lit) })
        val linear = linearSearchSelected && place.item == BarItem.Search
        CompositionLocalProvider(LocalIconStroke provides LocalIconStroke.current * if (linear) SELECTED_LINE else 1f) {
            CasaIcon(if (linear) place.icon else place.currentIcon, contentDescription = null, modifier = Modifier.align(Alignment.Center).size(iconSize).graphicsLayer { alpha = lit })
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
        with(scope) { drawRoundRect(color, Offset(start.value, at.top), Size(end.value - start.value, at.height), CornerRadius(at.height / 2)) }
    }
}
