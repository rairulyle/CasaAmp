package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.PlayerAction
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.ui.common.LinkRoom
import com.skullpluggery.casaamp.ui.common.TextFit
import com.skullpluggery.casaamp.ui.common.TitleGap
import com.skullpluggery.casaamp.ui.common.TouchTarget
import com.skullpluggery.casaamp.ui.common.TrackTitleFits
import com.skullpluggery.casaamp.ui.common.TrackTitleFitsLeast
import com.skullpluggery.casaamp.ui.common.TrackTitleFitsOneLine
import com.skullpluggery.casaamp.ui.common.TrackTitleFitsSmall
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.transportLeast

/* Heights are worked out from the text's lines, and what is drawn is a little lower. */
private val slack = 1.dp

private val mostGiven = 24.dp

/* The badge, a format in full and the source's icon, in the format's own letters. */
private const val QUALITY_EMS = 20.6f

/* What stands over the bar, fullest first. A `tight` one also gives up the gaps between the column's parts and has smaller text. */
internal enum class ColumnWords(val title: List<TextFit>, val lines: Int, val names: Boolean, val quality: Boolean, val tight: Boolean) {
    Full(TrackTitleFits, lines = 4, names = true, quality = true, tight = false),
    Rows(TrackTitleFitsOneLine, lines = 3, names = true, quality = true, tight = false),
    Short(TrackTitleFitsOneLine, lines = 2, names = true, quality = true, tight = false),
    Tight(TrackTitleFitsSmall, lines = 2, names = true, quality = true, tight = true),
    NoQuality(TrackTitleFitsSmall, lines = 2, names = true, quality = false, tight = true),
    TitleOnly(TrackTitleFitsLeast, lines = 1, names = false, quality = false, tight = true);

    val nameStyle get() = if (tight) CasaType.body else CasaType.rowTitle
    val titleGap get() = if (tight) 0.dp else TitleGap
}

/* The line with the times: `gap` above it, and whether what it says stands in the middle, over the speaker. */
internal data class ColumnTimes(val gap: Dp, val centred: Boolean)

/* `qualityBelow` is for a stack beside words that are too narrow for the quality: it then has the column's width under both. */
internal data class ColumnPlan(val place: PrimaryPlace, val words: ColumnWords, val source: Boolean, val transport: Dp, val qualityBelow: Boolean, val times: ColumnTimes) {
    val gap: Dp get() = gapOf(words)
}

/*
 * What gives way where the column is too low for all of it, so that play and its neighbors always stand whole:
 * the empty space, the artwork above it (WindowLayout.artMaxHeight), what the music plays from, the second line of the title,
 * the album's own row, the gaps and the size of the transport, the lyrics' card (holdsLyricsCard), the quality, and last the names.
 * What is not `timed`, a radio station, has no bar: its room, which every plan counts, pays for a gap that never goes.
 */
internal fun columnPlan(look: NowPlayingLook, actions: List<PlayerAction>, layout: WindowLayout, timed: Boolean = true): ColumnPlan {
    val place = primaryPlace(look, actions, layout)
    val more = when (look) {
        NowPlayingLook.COVER -> 0.dp
        NowPlayingLook.VINYL -> layout.turntableLeaves
    }
    val words = when (place) {
        PrimaryPlace.Row -> ColumnWords.entries.firstOrNull { layout.rowColumnHeight(it) <= layout.columnRoom + more + slack } ?: ColumnWords.TitleOnly
        PrimaryPlace.Stack -> ColumnWords.Full
        PrimaryPlace.StackBeside -> ColumnWords.entries.first { layout.heightOf(it) <= layout.roomAboveBar + more + slack }
    }
    return ColumnPlan(
        place = place,
        words = words,
        source = layout.columnHoldsSource && more >= 0.dp,
        transport = (layout.columnRoom + more - layout.heightOf(words) - layout.barHeight(words) - gapOf(words)).coerceIn(TouchTarget, layout.transportButton),
        qualityBelow = place == PrimaryPlace.StackBeside && layout.wordsBesidePillsNarrow && layout.stackOverQuality <= layout.roomAboveBar + more + slack,
        times = if (timed) ColumnTimes(gap = 0.dp, centred = false) else ColumnTimes(gap = CasaSpace.small, centred = layout.speakerBelowTimes),
    )
}

/* The card has its room at the bottom while the column over it keeps its names and its quality, and the window its artwork. */
internal val WindowLayout.holdsLyricsCard: Boolean
    get() = withLyricsCard().let { it.rowColumnHeight(ColumnWords.Tight) <= it.columnRoom + slack && (it.artShown || !withoutLyricsCard.artShown) }

private val WindowLayout.wordsBesidePillsNarrow get() = besidePillsWidth < emsOf(CasaType.body, QUALITY_EMS)

private val WindowLayout.stackOverQuality get() = tallestStack + qualityHeight

/* What a turntable above the text gives up for the column, where that little gives the quality its own line under the pills;
   less than nothing where it takes what the column has over the pills and the words beside them. A column with a row under
   the bar then keeps a line for the title and one each for the artist and the album. */
internal val WindowLayout.turntableGives: Dp
    get() {
        if (!artAbove || laptop != null) return 0.dp
        val spare = roomAboveBar - if (wordsBesidePillsNarrow) stackOverQuality else maxOf(tallestStack, wordsInFull)
        if (spare < 0.dp) return if (wordsBesidePillsNarrow && -spare <= mostGiven) -spare else 0.dp
        return -minOf(spare, columnRoom - rowColumnHeight(ColumnWords.Rows), artMostHeight - artMaxHeight).coerceAtLeast(0.dp)
    }

/* Whether each of the names under the title has a row of its own: where they do not fit beside each other and `free` rows are
   left. Else they share one, cut short. All in pixels. */
internal fun namesInRows(widths: List<Int>, separator: Int, room: Int, free: Int): Boolean =
    widths.size > 1 && free >= widths.size && widths.sum() + separator * (widths.size - 1) > room

private fun gapOf(words: ColumnWords) = if (words.tight) 0.dp else CasaSpace.small

private fun WindowLayout.barHeight(words: ColumnWords) = gapOf(words) + ProgressBarHeight + timesHeight

internal fun WindowLayout.heightOf(words: ColumnWords): Dp {
    val names = if (words.names) (lineOf(words.nameStyle) + LinkRoom) * (words.lines - 1) + words.titleGap else 0.dp
    val title = lineOf(words.title.first().style)
    val quality = if (words.quality) gapOf(words) + qualityHeight else 0.dp
    return if (words == ColumnWords.Full) wordsInFull else title + names + quality
}

private fun WindowLayout.rowColumnHeight(words: ColumnWords): Dp {
    val button = when {
        words == ColumnWords.Full -> transportButton
        words.tight -> TouchTarget
        else -> transportLeast
    }
    return heightOf(words) + barHeight(words) + gapOf(words) + button
}
