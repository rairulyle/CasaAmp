package com.skullpluggery.casaamp.ui.common

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.HERO_CONTENT_TOP
import com.skullpluggery.casaamp.theme.TURNTABLE_ASPECT

private val compactBelow = 600.dp
private val roomyFrom = 840.dp
private val barFitsFrom = 760.dp
private val shortBelow = 480.dp
private val heroMaxBottom = 270.dp
private val heroMaxBottomCompact = 300.dp
private val heroNameHeight = 170.dp
private val shelfCard = 126.dp
private val gridGap = CasaSpace.medium
private val touchedPanelMinWidth = 400.dp
private val settingsPanesFrom = 680.dp
private val connectBesideFrom = 900.dp
private val coverFrom = 700.dp
private val coverHeightFrom = 520.dp
private val deckTextWidth = 340.dp
private val oneButtonRowFrom = 382.dp
private const val PANEL_WIDTH = 0.4f
private const val ART_HEIGHT_ABOVE = 0.45f
private val artLeastHeight = 120.dp
private val columnHeight = 400.dp
private val columnHeightTwoRows = 450.dp
private const val ART_WIDTH_BESIDE = 0.44f

@Immutable
data class Edges(val start: Dp = 0.dp, val top: Dp = 0.dp, val end: Dp = 0.dp, val bottom: Dp = 0.dp)

/* Every size and arrangement that follows from the window, in one place. On a TV's 960 by 540 dp each value is the one
   the screens were designed with. `insets` are the system's bars and the display's cutout; on a TV there are none. */
@Immutable
data class WindowLayout(val width: Dp, val height: Dp, val television: Boolean, val insets: Edges = Edges()) {
    /* A phone, or a foldable's cover screen: one column, panels over the whole window. */
    val compact = width < compactBelow
    private val short = height < shortBelow

    /* What content keeps clear of: the screen's margins, or the system's bars where those reach further. */
    val edges = marginsOf(
        across = when {
            compact -> CasaSpace.small
            width < roomyFrom -> CasaSpace.medium
            else -> CasaSpace.edgeHorizontal
        },
        down = if (width < roomyFrom) CasaSpace.control else CasaSpace.edgeVertical,
    )

    /* For text that stands on its own, without a list's room for the focus ring beside it. */
    val textEdges = edges.copy(start = maxOf(edges.start, CasaSpace.large), end = maxOf(edges.end, CasaSpace.large))

    /* The four destinations and the compact player go to the bottom where they do not fit beside each other at the top. */
    val sectionsBelow = width < barFitsFrom

    /* Where Home's shelves and Library's tabs begin; null where the hero would take the room they need. */
    val heroBottom: Dp? = (height * HERO_CONTENT_TOP).coerceAtMost(if (compact) heroMaxBottomCompact else heroMaxBottom).takeUnless { short }

    /* Where the hero's artwork has faded out: beside its name, or above it in a window too narrow for both. */
    val heroArtBottom: Dp? = heroBottom?.let { if (compact) it - heroNameHeight else it }

    val libraryColumns = ((width - edges.start - edges.end - CasaSpace.control * 2 + gridGap) / (shelfCard + gridGap)).toInt().coerceAtLeast(2)

    val panelWidth = when {
        television -> width * PANEL_WIDTH
        compact -> width
        else -> (width * PANEL_WIDTH).coerceAtLeast(touchedPanelMinWidth)
    }

    /* Else the categories stand alone and open their rows over them. */
    val settingsPanes = width >= settingsPanesFrom

    val connectBeside = width >= connectBesideFrom

    val itemArtSize = if (compact || short) 160.dp else 256.dp

    /* A finger needs more than a focus ring does. */
    val menuRowHeight = if (television) MenuRowHeight else 48.dp
    val letterSize = if (television) 36.dp else 44.dp

    /* Now playing. The cover fills the window's side or middle, with the text over it, only in a wide enough window; else
       the artwork stands beside the text or, in an upright window, above it. The turntable reaches from edge to edge
       where that leaves the text its room, and is a tile elsewhere. */
    val artAbove = width < height
    val coverBehindText = !artAbove && width >= coverFrom && height >= coverHeightFrom
    val deckToEdges = !artAbove && width - height * TURNTABLE_ASPECT >= deckTextWidth
    val artMaxHeight: Dp
        get() {
            val below = if (sideButtonsPerRow == Int.MAX_VALUE) columnHeight else columnHeightTwoRows
            return (height * ART_HEIGHT_ABOVE).coerceAtMost(height - edges.top - edges.bottom - below)
        }
    val artShown = if (artAbove) artMaxHeight >= artLeastHeight else !(compact && short)
    val artMaxWidth get() = width * ART_WIDTH_BESIDE
    val sideButtonsPerRow: Int
        get() {
            val taken = if (artAbove || compact) textEdges.start + textEdges.end else artMaxWidth + textEdges.start * 2 + textEdges.end
            return if (deckToEdges || width - taken >= oneButtonRowFrom) Int.MAX_VALUE else 4
        }

    private fun marginsOf(across: Dp, down: Dp) = Edges(
        start = clear(across, insets.start),
        top = clear(down, insets.top),
        end = clear(across, insets.end),
        bottom = clear(down, insets.bottom),
    )

    private fun clear(margin: Dp, inset: Dp) = if (inset > 0.dp) maxOf(margin, inset + CasaSpace.small) else margin
}

val LocalWindowLayout = staticCompositionLocalOf { WindowLayout(960.dp, 540.dp, television = true) }

fun isTelevision(packages: PackageManager): Boolean = packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

@Composable
fun ProvideWindowLayout(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val television = remember(context) { isTelevision(context.packageManager) }
    val size = LocalWindowInfo.current.containerSize
    val layout = with(LocalDensity.current) {
        WindowLayout(size.width.toDp(), size.height.toDp(), television, if (television) Edges() else systemEdges())
    }
    CompositionLocalProvider(LocalWindowLayout provides layout, content = content)
}

@Composable
private fun systemEdges(): Edges {
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return with(density) {
        Edges(insets.getLeft(density, direction).toDp(), insets.getTop(density).toDp(), insets.getRight(density, direction).toDp(), insets.getBottom(density).toDp())
    }
}
