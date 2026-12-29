package com.skullpluggery.casaamp.ui.common

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.HERO_CONTENT_TOP
import com.skullpluggery.casaamp.theme.TURNTABLE_ASPECT

private val compactBelow = 600.dp
private val roomyFrom = 840.dp
private val barFitsFrom = 760.dp
private val shortBelow = 480.dp
private val heroMaxBottom = 270.dp
private val shelfCard = 126.dp
private val gridGap = CasaSpace.medium
private val touchedPanelMinWidth = 400.dp
private val settingsPanesFrom = 680.dp
private val connectBesideFrom = 900.dp
private val coverFrom = 700.dp
/* Eight buttons in a column. */
private val sideColumnHeight = 472.dp
private val deckTextWidth = 340.dp
private val oneButtonRowFrom = 382.dp
private const val HOME_HERO_HEIGHT = 0.6f
private const val PANEL_WIDTH = 0.4f
private const val ART_HEIGHT_ABOVE = 0.45f
private val artLeastHeight = 120.dp
private val columnHeight = 400.dp
private val columnHeightTwoRows = 450.dp

/* Now playing's column, from its own pieces: a line of the title, one of the names, the quality, the line that names the
   buttons, and the bar with the transport under it. */
private val titleLine = 38.dp
private val namesLine = 38.dp
private val qualityLine = 44.dp
private val buttonsLabel = 32.dp
private val sourceLine = 26.dp
/* A line in two rows between two of one. */
private val lyricsRoom = 180.dp
private val barAndTransport = 96.dp
private val buttonsRoom = CasaSpace.small * 2

/* The least a finger should have to press. */
val TouchTarget = 48.dp
private const val ART_WIDTH_BESIDE = 0.44f

@Immutable
data class Edges(val start: Dp = 0.dp, val top: Dp = 0.dp, val end: Dp = 0.dp, val bottom: Dp = 0.dp)

/* The fold of a device that stands half open, as the strip of the window from `start` to `end`: `upright` as in a book, else
   lying as in a laptop. */
@Immutable
data class Hinge(val upright: Boolean, val start: Dp, val end: Dp)

/* Every size and arrangement that follows from the window, in one place. On a TV's 960 by 540 dp each value is the one
   the screens were designed with. `insets` are the system's bars and the display's cutout; on a TV there are none. */
@Immutable
data class WindowLayout(
    val width: Dp,
    val height: Dp,
    val television: Boolean,
    val insets: Edges = Edges(),
    val fontScale: Float = 1f,
    val hinge: Hinge? = null,
) {
    val book = hinge?.takeIf { it.upright }
    val laptop = hinge?.takeUnless { it.upright }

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

    /* The four destinations and the compact player go to the bottom where they do not fit beside each other at the top, and
       in a book, whose fold then lies between two of them. */
    val sectionsBelow = width < barFitsFrom || book != null

    /* What the compact player at the bottom leaves free at its end: in a book it keeps to the first half. */
    val playerEnd = book?.let { (width - edges.end - it.start + CasaSpace.small).coerceAtLeast(0.dp) } ?: 0.dp

    /* Where a TV's Home shelves and Library's tabs begin; null where the hero would take the room they need, and where it would
       only repeat the compact player at the bottom. */
    val heroBottom: Dp? = (height * HERO_CONTENT_TOP).coerceAtMost(heroMaxBottom).takeUnless { short || sectionsBelow }

    /* Home's own hero, on a device used by touch, runs from the window's top edge to here. */
    val homeHeroHeight = height * HOME_HERO_HEIGHT
    val homeHeroLow = short && !sectionsBelow

    /* Library's heart, letters, source and order stand under its tabs where the row does not hold both. */
    val chipsBelowTabs = width < roomyFrom && !short

    val libraryColumns = ((width - edges.start - edges.end - CasaSpace.control * 2 + gridGap) / (shelfCard + gridGap)).toInt().coerceAtLeast(2)

    val panelWidth = when {
        television -> width * PANEL_WIDTH
        compact -> width
        book != null -> width - book.end
        else -> (width * PANEL_WIDTH).coerceAtLeast(touchedPanelMinWidth)
    }

    /* Else the categories stand alone and open their rows over them. */
    val settingsPanes = width >= settingsPanesFrom

    /* In a book the panes meet at the fold. */
    val settingsCategoriesWidth = book?.let { it.start - edges.start - CasaSpace.control - CasaSpace.small } ?: 264.dp
    val settingsPanesGap = CasaSpace.medium + (book?.let { it.end - it.start } ?: 0.dp)

    val connectBeside = width >= connectBesideFrom

    val itemArtSize = if (compact || short) 160.dp else 256.dp

    /* An item page's actions besides Play, Shuffle and the like go in a menu where they would push its tracks out of sight. */
    val itemActionsInMenu = compact || short

    /* A finger needs more than a focus ring does. */
    val menuRowHeight = if (television) MenuRowHeight else TouchTarget
    val letterSize = if (television) 36.dp else 44.dp

    /* Now playing. The cover fills the window's side or middle, with the text over it, only on a television; else
       the artwork stands beside the text or, in an upright window, above it. On a TV the turntable is as
       high as the window and fills its side; elsewhere it stands on the backdrop in the artwork's place. At a fold the artwork takes one half and the text and the
       controls the other. */
    val artAbove = if (hinge != null) laptop != null else width < height
    val coverBehindText = television && hinge == null && !artAbove && width >= coverFrom && height - edges.top - edges.bottom >= sideColumnHeight
    private val columnBesideWide = hinge == null && !artAbove && width - height * TURNTABLE_ASPECT >= deckTextWidth
    val deckToEdges = television && columnBesideWide
    val artMaxHeight: Dp
        get() {
            val below = if (sideButtonsPerRow == Int.MAX_VALUE) columnHeight else columnHeightTwoRows
            return (height * ART_HEIGHT_ABOVE).coerceAtMost(height - edges.top - edges.bottom - below)
        }
    val artShown = hinge != null || if (artAbove) artMaxHeight >= artLeastHeight else !(compact && short)
    val artMaxWidth get() = width * ART_WIDTH_BESIDE
    val sideButtonsPerRow: Int
        get() {
            val taken = when {
                book != null -> book.end + CasaSpace.large + textEdges.end
                artAbove || compact -> textEdges.start + textEdges.end
                else -> artMaxWidth + textEdges.start * 2 + textEdges.end
            }
            return if (columnBesideWide || width - taken >= oneButtonRowFrom) Int.MAX_VALUE else 4
        }

    private val columnRoom: Dp
        get() = when {
            laptop != null -> height - laptop.end - CasaSpace.medium - edges.bottom
            artAbove && artShown -> height - edges.top - artMaxHeight - CasaSpace.medium - edges.bottom
            else -> height - edges.top - edges.bottom
        }

    /* The column in full: a title and names of three lines, and a line above the buttons that names them. What the music
       plays from stands above the title only where there is room besides. */
    private val columnInFull get() = (titleLine + namesLine * 2 + qualityLine + buttonsLabel) * fontScale + buttonRows + buttonsRoom + barAndTransport
    private val columnAtLeast get() = (titleLine + namesLine + qualityLine) * fontScale + buttonRows + buttonsRoom + barAndTransport
    private val buttonRows get() = if (sideButtonsPerRow == Int.MAX_VALUE) TouchTarget else TouchTarget * 2 + CasaSpace.small

    /* Too low for all of it, the column keeps one line for the title and one for the names, and drops the one above the
       buttons. Lower still it scrolls, with the buttons' room kept, so no control is ever squeezed. */
    val columnShort get() = columnRoom < columnInFull
    val columnHoldsSource get() = columnRoom >= columnInFull + sourceLine * fontScale

    /* Room for lyrics between the text and the buttons, which then both stay. */
    val columnHoldsLyrics get() = columnRoom >= columnInFull + sourceLine * fontScale + lyricsRoom
    val columnButtons get() = columnMiddle + buttonsLabel * fontScale
    val columnScrolls get() = columnRoom < columnAtLeast
    val columnMiddle get() = buttonRows + buttonsRoom

    private fun marginsOf(across: Dp, down: Dp) = Edges(
        start = clear(across, insets.start),
        top = clear(down, insets.top),
        end = clear(across, insets.end),
        bottom = clear(down, insets.bottom),
    )

    private fun clear(margin: Dp, inset: Dp) = if (inset > 0.dp) maxOf(margin, inset + CasaSpace.small) else margin
}

val LocalWindowLayout = staticCompositionLocalOf { WindowLayout(960.dp, 540.dp, television = true) }

fun isTelevision(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

@Composable
fun ProvideWindowLayout(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val television = remember(context) { isTelevision(context) }
    val size = LocalWindowInfo.current.containerSize
    val fold = if (television) null else rememberFold()
    val layout = with(LocalDensity.current) {
        WindowLayout(
            width = size.width.toDp(),
            height = size.height.toDp(),
            television = television,
            insets = if (television) Edges() else systemEdges(),
            fontScale = fontScale,
            hinge = fold?.let { hingeOf(it, IntSize(size.width, size.height), this) },
        )
    }
    CompositionLocalProvider(LocalWindowLayout provides layout, content = content)
}

/* Only a fold that parts the window counts: one lying flat hides nothing and is not in anyone's way. */
@Composable
private fun rememberFold(): FoldingFeature? {
    val activity = LocalActivity.current ?: return null
    return produceState<FoldingFeature?>(null, activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL }
        }
    }.value
}

private fun hingeOf(fold: FoldingFeature, window: IntSize, density: Density): Hinge? {
    val upright = fold.orientation == FoldingFeature.Orientation.VERTICAL
    val (start, end) = if (upright) fold.bounds.left to fold.bounds.right else fold.bounds.top to fold.bounds.bottom
    val length = if (upright) window.width else window.height
    return with(density) { Hinge(upright, start.toDp(), end.toDp()).takeIf { start > 0 && end < length } }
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
