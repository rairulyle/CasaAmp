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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.skullpluggery.casaamp.core.layout.BarArrangement
import com.skullpluggery.casaamp.core.layout.barArrangement
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalIconStroke
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.theme.heightFor
import com.skullpluggery.casaamp.theme.iconStroke
import com.skullpluggery.casaamp.ui.tv.nowplaying.ProgressBarHeight

private val compactBelow = 600.dp
private val roomyFrom = 840.dp
private val shortBelow = 480.dp
private val shelfCard = 126.dp
private val gridGap = CasaSpace.medium
private val itemArtSmall = 160.dp
private val itemArtLarge = 256.dp

/* Play, Shuffle, the like and the menu beside each other. */
private val itemButtonsWidth = 320.dp
private val touchedPanelMinWidth = 400.dp
private val settingsPanesFrom = 680.dp
private val connectBesideFrom = 900.dp
private val connectGapLeast = 48.dp
private val deckTextWidth = 340.dp

/* What a turntable that fills the left half leaves before the text's own margin, for its shadow. */
internal val besideDeck = 14.dp
private const val HOME_HERO_HEIGHT = 0.6f

/* A shelf with its title and its cards' names, clear of the window's edge. */
private val shelfRoom = 258.dp
private val homeHeroLowBelow = 600.dp
private const val PANEL_WIDTH = 0.4f
private const val ART_HEIGHT_ABOVE = 0.6f
private val artLeastHeight = 120.dp

/* A transport button in an upright or narrow window, as a part of the width. */
private const val TRANSPORT_WIDTH = 0.21f

/* Over and under a name, which is a link, and between the title and the names. */
val LinkRoom = CasaSpace.focusRingWidth * 2
val TitleGap = CasaSpace.small / 2
private val playInViewBelow = 720.dp
private val namesApartBelow = 480.dp
private val qualityLineLeast = 36.dp

/* Between the times the speaker has its icon and its ends besides its name, of a dozen letters for a common room. The
   widest time is one with hours. */
private val speakerEnds = 38.dp
private const val FONT_HEIGHT = 1.172f
private const val ROOM_NAME_EMS = 6.2f
private const val TIME_EMS = 3.9f
private const val SHORT_TIME_EMS = 2.8f
private const val SHELF_TITLE_EMS = 3.6f
private const val SORT_EMS = 7.2f

/* The source's round chip, the sort chip's own room beside its words, and the gaps. */
private val aroundShelfActions = 148.dp
private val volumeBarLeast = 56.dp
private val volumeBarMost = 96.dp

/* The volume's glyph, which mutes, and the end of its ring after the bar. */
internal val VolumeGlyph = 40.dp
private val aroundVolumeBar = VolumeGlyph + CasaSpace.control
internal val transportLeast = 64.dp
private val transportMost = 96.dp

/* The least a finger should have to press. */
val TouchTarget = 48.dp

val IndexBarWidth = 32.dp
private const val ART_WIDTH_BESIDE = 0.44f

/* An upright window up to this much higher than wide, as an open foldable's, still has room for two columns. */
private const val COLUMNS_UP_TO = 4 / 3f

/* From here on half of an upright window holds a speaker's name and the volume's bar between the times. */
private val artInHalfFrom = 700.dp

@Immutable
data class Edges(val start: Dp = 0.dp, val top: Dp = 0.dp, val end: Dp = 0.dp, val bottom: Dp = 0.dp)

/* The fold of a device that stands half open, as the strip of the window from `start` to `end`: `upright` as in a book, else
   lying as in a laptop. */
@Immutable
data class Hinge(val upright: Boolean, val start: Dp, val end: Dp)

/* A TV has no bars, but may cut the picture's edge off: the lyrics' card at the bottom stands clear of it. */
internal val TelevisionInsets = Edges(bottom = CasaSpace.edgeVertical - CasaSpace.small)

/* Every size and arrangement that follows from the window, in one place. On a TV's 960 by 540 dp each value is the one
   the screens were designed with. `insets` are the system's bars and the display's cutout; on a TV there are no bars, and
   only what the lyrics' card has to clear counts.
   `lyricsCard` is the part of the insets' bottom that now playing's lyrics take: it comes and goes with the track.
   `textScale` is the system's own scale, which enlarges small text more than large; without it all text grows by `fontScale`.
   `deck` is whether now playing shows its turntable. `pillsTake` is what its buttons, in a column at the end, leave the text
   beside them less of its column's width. */
@Immutable
data class WindowLayout(
    val width: Dp,
    val height: Dp,
    val television: Boolean,
    val insets: Edges = Edges(),
    val fontScale: Float = 1f,
    val hinge: Hinge? = null,
    val lyricsCard: Dp = 0.dp,
    val textScale: Density? = null,
    val deck: Boolean = true,
    val pillsTake: Dp = 0.dp,
) {
    val book = hinge?.takeIf { it.upright }
    val laptop = hinge?.takeUnless { it.upright }

    /* A phone, or a foldable's cover screen: one column, panels over the whole window. */
    val compact = width < compactBelow
    private val short = height < shortBelow

    /* Over a keyboard a low window has room for a field and little else. */
    fun panelTitleShown(keyboard: Boolean) = television || !short || !keyboard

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

    val bars = barArrangement(width.value, height.value, television, book = book != null)
    val sectionsBelow = bars != BarArrangement.ONE_AT_TOP

    /* What the compact player at the bottom leaves free at its end: in a book it keeps to the first half. */
    val playerEnd = book?.let { (width - edges.end - it.start + CasaSpace.small).coerceAtLeast(0.dp) } ?: 0.dp

    /* Home's own hero runs from the window's top edge to here, and leaves a shelf in view where the window has the height for
       both. In a low one its title keeps to a line. */
    val homeHeroHeight = (height * HOME_HERO_HEIGHT).let { if (short) it else it.coerceAtMost(height - shelfRoom) }
    val homeHeroLow = height < homeHeroLowBelow && bars != BarArrangement.TWO_AT_BOTTOM

    /* The hero's item in Home's list starts `above` below the window's top edge and ends where the shelves begin. That is
       the same place whatever it shows and before anything of it is known, so nothing moves under a finger. */
    fun homeHeroItemHeight(above: Dp) = (homeHeroHeight - above).coerceAtLeast(0.dp)

    /* Library's heart, letters, source and order stand under its tabs where the row does not hold both. */
    val chipsBelowTabs = width < roomyFrom && !short

    /* In a book as many on each side of the fold. */
    val libraryColumns = ((width - edges.start - edges.end - CasaSpace.control * 2 + gridGap) / (shelfCard + gridGap)).toInt()
        .let { if (book != null) it - it % 2 else it }
        .coerceAtLeast(2)

    /* The bar of letters stands in the margin beside Library's list; this much of it does not fit there. */
    val indexBarInList = (IndexBarWidth - (edges.end - insets.end)).coerceAtLeast(0.dp)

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

    /* In a book the form has the first half, and the other ways to sign in the second. */
    val connectBeside = width >= connectBesideFrom || book != null
    val connectFormWidth = book?.let { it.start - textEdges.start - CasaSpace.medium }
    val connectGap = book?.let { it.end - it.start + CasaSpace.medium * 2 } ?: connectGapLeast

    /* A short phone's page has its play button in view without scrolling, and clear of the fade over the bars under a high
       status bar. Beside the artwork the buttons have the room for one row. */
    val itemArtSize = when {
        compact && height < playInViewBelow -> 100.dp
        compact || short -> itemArtSmall
        else -> (width - edges.start - edges.end - CasaSpace.control * 2 - CasaSpace.large - itemButtonsWidth).coerceIn(itemArtSmall, itemArtLarge)
    }

    /* In a book the words begin past the fold. */
    val itemArtGap = book?.let { (it.end + CasaSpace.medium - edges.start - CasaSpace.control - itemArtSize).coerceAtLeast(CasaSpace.large) } ?: CasaSpace.large

    /* What a shelf is sorted by stands under the shelf's title where one row does not hold both and a chip for the source. */
    val shelfActionsBelow = compact && width - edges.start - edges.end < emsOf(CasaType.rowTitle, SHELF_TITLE_EMS) + emsOf(CasaType.body, SORT_EMS) + aroundShelfActions

    /* A finger needs more than a focus ring does. */
    val menuRowHeight = if (television) MenuRowHeight else TouchTarget

    /* Now playing: the artwork beside the text or, in a narrow window or one much higher than wide, above it. The turntable has the
       window's left half, so that it fills it from top to bottom; where the window is too low for that it stands in the artwork's place. At a fold the artwork takes one half and the text and the
       controls the other. */
    val artAbove = if (hinge != null) laptop != null else width < height && (compact || height > width * COLUMNS_UP_TO)
    val deckInHalf = hinge == null && !artAbove && width / 2 >= deckTextWidth && (television || deck && TurntableFit(textBelow = false).heightFor(width / 2) <= height)
    val artMostHeight get() = height * ART_HEIGHT_ABOVE
    val artMaxHeight: Dp
        get() {
            val overAllWords = artMostHeight.coerceAtMost(roomAboveTitle - CasaSpace.medium - CasaSpace.small - transportButton)
            val overFewWords = height - edges.top - edges.bottom - titleLine - namesLine - CasaSpace.small - qualityHeight - barAndTimes - CasaSpace.medium - CasaSpace.small - transportLeast
            /* Over the lyrics' card the words give way before the artwork goes. */
            return if (lyricsCard > 0.dp && overAllWords < artLeastHeight && overFewWords >= artLeastHeight) artLeastHeight else overAllWords
        }
    val artShown = hinge != null || if (artAbove) artMaxHeight >= artLeastHeight else !(compact && short)
    val artMaxWidth get() = if (width in artInHalfFrom..<height) width / 2 else width * ART_WIDTH_BESIDE
    private val halfRoom get() = if (laptop != null) height - laptop.end - CasaSpace.medium - edges.bottom else height - edges.top - edges.bottom
    val columnRoom: Dp
        get() = if (laptop == null && artAbove && artShown) halfRoom - artMaxHeight - CasaSpace.medium else halfRoom
    val columnStart: Dp
        get() = when {
            book != null -> book.end + CasaSpace.large
            laptop != null || artAbove || !artShown -> textEdges.start
            else -> (if (deckInHalf) width / 2 + besideDeck else artMaxWidth) + CasaSpace.large
        }
    val columnWidth: Dp get() = width - columnStart - textEdges.end - pillsTake

    /* Under the system's bar, or in a TV's margin: where now playing's handle begins, and where a list over it may. */
    val handleTop get() = if (television) edges.top - CasaSpace.small else insets.top

    /* What each part of the column takes, as high as its text at this size of the system's font. */
    val titleLine get() = lineOf(CasaType.trackTitle)
    val namesLine get() = lineOf(CasaType.rowTitle) + LinkRoom + TitleGap
    val qualityHeight get() = maxOf(qualityLineLeast, lineOf(CasaType.body))
    val sourceLine get() = lineOf(CasaType.caption) + LinkRoom
    val timesLine get() = lineOf(CasaType.timecode)
    val timesHeight get() = if (speakerBelowTimes) timesLine + TouchTarget else TouchTarget
    private val barAndTimes get() = CasaSpace.small + ProgressBarHeight + timesHeight

    /* At a large font a narrow column has no room for a room's name between the times, and gives it a line of its own. */
    val speakerBelowTimes: Boolean
        get() {
            val between = columnWidth - emsOf(CasaType.timecode, TIME_EMS) * 2 - speakerEnds
            val room = halfRoom - titleLine - namesLine - CasaSpace.small - qualityHeight - ProgressBarHeight - TouchTarget - transportLeast
            return between < emsOf(CasaType.caption, ROOM_NAME_EMS) && room >= timesLine
        }

    /* How long the volume's bar beside the speaker's name is, or null where the name would lose its room to it. `short` is
       for an item of less than an hour, whose times are narrower. */
    fun volumeBar(short: Boolean): Dp? {
        val times = if (speakerBelowTimes) 0.dp else emsOf(CasaType.timecode, if (short) SHORT_TIME_EMS else TIME_EMS) * 2
        return (columnWidth - times - emsOf(CasaType.caption, ROOM_NAME_EMS) - CasaSpace.small * 2 - aroundVolumeBar)
            .coerceAtMost(volumeBarMost)
            .takeIf { it >= volumeBarLeast }
    }

    fun emsOf(style: TextStyle, ems: Float): Dp = scaled(style.fontSize) * ems

    /* The system enlarges a line's height by less than its text, and a line is never lower than the text's font. */
    fun lineOf(style: TextStyle): Dp = maxOf(scaled(style.lineHeight), scaled(style.fontSize) * FONT_HEIGHT)

    private fun scaled(size: TextUnit): Dp = textScale?.run { size.toDp() } ?: (size.value * fontScale).dp

    /* The transport, high as well as wide. Above it the column has the title and names, of four lines at
       most, and the bar with the times. The artwork above gets all the room these leave. */
    val transportButton: Dp
        get() = if (compact || artAbove) ((width - textEdges.start - textEdges.end) * TRANSPORT_WIDTH).coerceIn(transportLeast, transportMost) else transportLeast

    /* A wide column mostly holds the artist and the album on one line; a narrow one keeps a row for each. */
    val nameRows get() = if (columnWidth < namesApartBelow) 2 else 1

    /* All the lines of a long title over the names, or in a wide column a line of its own over two of names. The first may reach
       into the gap above. Whatever the title needs of it, what stands under it keeps its place. */
    val wordsInFull: Dp
        get() {
            val title = TrackTitleFits.maxOf { lineOf(it.style) * it.lines }
            return maxOf(titleLine + namesLine * 2, title + namesLine * nameRows - CasaSpace.small) + CasaSpace.small + qualityHeight
        }
    val roomAboveTitle get() = height - edges.top - edges.bottom - wordsInFull - barAndTimes
    val roomAboveBar get() = columnRoom - barAndTimes
    private val columnInFull get() = wordsInFull + barAndTimes + CasaSpace.small + transportButton

    /* What the music plays from stands above the title only where there is room besides all of the column. ColumnPlan says
       what gives way where there is not even that. */
    val columnHoldsSource get() = columnRoom >= columnInFull + sourceLine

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
            insets = if (television) TelevisionInsets else systemEdges(),
            fontScale = fontScale,
            textScale = this,
            hinge = fold?.let { hingeOf(it, IntSize(size.width, size.height), this) },
        )
    }
    CompositionLocalProvider(LocalWindowLayout provides layout, LocalIconStroke provides iconStroke(television), content = content)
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
