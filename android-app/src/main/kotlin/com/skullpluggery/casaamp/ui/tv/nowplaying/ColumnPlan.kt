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
internal val slack = 1.dp

/* The badge, a format in full and the source's icon, in the format's own letters. */
private const val QUALITY_EMS = 20.6f

/* What stands over the bar, fullest first. A `tight` one also gives up the gaps between the column's parts and has smaller
   text. One with a `badge` has only that of the quality, after the names. */
internal enum class ColumnWords(val title: List<TextFit>, val lines: Int, val names: Boolean, val quality: Boolean, val tight: Boolean, val badge: Boolean = false) {
    Full(TrackTitleFits, lines = 4, names = true, quality = true, tight = false),
    Rows(TrackTitleFitsOneLine, lines = 3, names = true, quality = true, tight = false),
    Short(TrackTitleFitsOneLine, lines = 2, names = true, quality = true, tight = false),
    Tight(TrackTitleFitsSmall, lines = 2, names = true, quality = true, tight = true),
    NoQuality(TrackTitleFitsSmall, lines = 2, names = true, quality = false, tight = true),
    TitleOnly(TrackTitleFitsLeast, lines = 1, names = false, quality = false, tight = true),
    Badge(TrackTitleFitsOneLine, lines = 3, names = true, quality = false, tight = false, badge = true),
    BadgeShort(TrackTitleFitsOneLine, lines = 2, names = true, quality = false, tight = false, badge = true),
    BadgeTight(TrackTitleFitsSmall, lines = 2, names = true, quality = false, tight = true, badge = true);

    val nameStyle get() = if (tight) CasaType.body else CasaType.rowTitle
    val titleGap get() = if (tight) 0.dp else TitleGap
}

/* The line with the times: `gap` above it, and whether what it says stands in the middle, over the speaker. */
internal data class ColumnTimes(val gap: Dp, val centred: Boolean)

/* `qualityBelow` is for a stack over the bar beside words that are too narrow for the quality: it then has the column's width
   under both. Without the `speaker` the line with the times is only that. */
internal data class ColumnPlan(val place: PrimaryPlace, val words: ColumnWords, val source: Boolean, val transport: Dp, val qualityBelow: Boolean, val times: ColumnTimes, val speaker: Boolean = true) {
    val gap: Dp get() = gapOf(words)
}

/*
 * What gives way where the column is too low for all of it, so that play and its neighbors always stand whole:
 * the empty space, the artwork above it (WindowLayout.artMaxHeight), what the music plays from, the second line of the title,
 * the album's own row, the gaps and the size of the transport, the lyrics' card (holdsLyricsCard), the quality, and last the names.
 * Over a turntable above the text it is another order: vinylColumn. What is not `timed`, a radio station, has no bar: its room, which every plan counts, pays for a gap that never goes.
 */
internal fun columnPlan(look: NowPlayingLook, actions: List<PlayerAction>, layout: WindowLayout, timed: Boolean = true): ColumnPlan {
    val place = primaryPlace(look, actions, layout)
    val over = if (look == NowPlayingLook.VINYL && layout.vinylAbove) if (place == PrimaryPlace.PillRow) layout.vinylRow else layout.vinylColumn else null
    val words = over?.words ?: when (place) {
        PrimaryPlace.Row, PrimaryPlace.PillRow -> inRow.firstOrNull { layout.rowColumnHeight(it) <= layout.columnRoom + slack } ?: ColumnWords.TitleOnly
        PrimaryPlace.Stack -> ColumnWords.Full
        PrimaryPlace.StackBeside -> inRow.firstOrNull { layout.blockHeight(place, it) <= layout.columnRoom + slack } ?: ColumnWords.TitleOnly
    }
    val column = layout.columnIn(place)
    val qualityBelow = place == PrimaryPlace.StackBeside && layout.artAbove && layout.wordsBesidePillsNarrow && (over != null || layout.stackOverQuality <= layout.roomAboveBar + slack)
    return ColumnPlan(
        place = place,
        words = words,
        source = if (over == null) layout.columnHoldsSource else place == PrimaryPlace.StackBeside && layout.heightOf(words) - (if (qualityBelow) layout.qualityUnder else 0.dp) + layout.sourceLine <= stackHeight(MOST_PILLS),
        transport = (layout.columnRoom - layout.heightOf(words) - layout.barHeight(words) - gapOf(words)).coerceIn(TouchTarget, layout.transportButton),
        qualityBelow = qualityBelow,
        times = if (timed) ColumnTimes(gap = 0.dp, centred = false) else ColumnTimes(gap = CasaSpace.small, centred = column.speakerBelowTimes && over?.speaker != false),
        speaker = over?.speaker != false,
    )
}

private val inRow = ColumnWords.entries.filter { !it.badge }

/* The card has its room at the bottom while the column over it keeps its names and its quality, and the window its artwork:
   a cover, or a record that fills the window. */
internal fun WindowLayout.holdsLyricsCard(look: NowPlayingLook): Boolean = withLyricsCard().let {
    if (look == NowPlayingLook.VINYL && vinylAbove) it.vinylColumn.run { words.quality && speaker && it.vinylFills(this) }
    else it.rowColumnHeight(ColumnWords.Tight) <= it.columnRoom + slack && (it.artShown || !withoutLyricsCard.artShown)
}

internal val WindowLayout.qualityUnder get() = CasaSpace.small + qualityHeight

/* What the pills, the words and the bar with the line under it take, for a title and names of any length. */
internal fun WindowLayout.blockHeight(place: PrimaryPlace, words: ColumnWords, speaker: Boolean = true, qualityBelow: Boolean = artAbove && wordsBesidePillsNarrow): Dp =
    columnIn(place).run { blockHeight(place, heightOf(words), barHeight(words, speaker), qualityBelow) }

internal fun WindowLayout.blockHeight(place: PrimaryPlace, words: Dp, bar: Dp, qualityBelow: Boolean): Dp = when (place) {
    PrimaryPlace.Row -> words + bar
    PrimaryPlace.PillRow -> pillSize.height + pillRowGap + words + bar
    PrimaryPlace.Stack -> stackHeight(MOST_PILLS) + stackGap + words + bar
    PrimaryPlace.StackBeside -> if (artAbove) {
        val under = if (qualityBelow) qualityUnder else 0.dp
        maxOf(stackHeight(MOST_PILLS), words - under) + under + bar
    } else {
        maxOf(stackHeight(MOST_PILLS), words + bar)
    }
}

private val WindowLayout.wordsBesidePillsNarrow get() = besidePillsWidth < emsOf(CasaType.body, QUALITY_EMS)

private val WindowLayout.stackOverQuality get() = tallestStack + qualityHeight

/* Whether each of the names under the title has a row of its own: where they do not fit beside each other and `free` rows are
   left. Else they share one, cut short. All in pixels. */
internal fun namesInRows(widths: List<Int>, separator: Int, room: Int, free: Int): Boolean =
    widths.size > 1 && free >= widths.size && widths.sum() + separator * (widths.size - 1) > room

private fun gapOf(words: ColumnWords) = if (words.tight) 0.dp else CasaSpace.small

internal fun WindowLayout.barHeight(words: ColumnWords, speaker: Boolean = true) = gapOf(words) + ProgressBarHeight + if (speaker) timesHeight else timesLine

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
