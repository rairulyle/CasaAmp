package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.ArmEnds
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.theme.heightFor
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.besideDeck

/* The section that the turntable fills, up to the window's edges and to the text, and how. */
internal class VinylPlace(val fit: TurntableFit, val modifier: Modifier)

/* The lyrics' card stands under the text, so a turntable beside the text keeps its size. One above the text has the whole
   window: the buttons and the words float over its lower part. */
internal val WindowLayout.vinylPlace: VinylPlace
    get() {
        fun beside(section: Dp) = TurntableFit(textBelow = false, top = if (section > width / 2 - handleLength / 2) belowHandle else belowBar, bottom = if (television) 0.dp else armMargin)
        return when {
            deckInHalf -> VinylPlace(beside(width / 2), Modifier.padding(end = besideDeck).width(width / 2).fillMaxHeight())
            laptop != null -> VinylPlace(TurntableFit(textBelow = true, top = belowBar, end = insets.end, bottom = armMargin * 2 - CasaSpace.medium), Modifier.fillMaxSize())
            book != null -> VinylPlace(beside(book.start), Modifier.fillMaxSize())
            artAbove -> vinylColumn.let { VinylPlace(TurntableFit(textBelow = true, top = belowBar, end = insets.end, bottom = height - belowBar - it.turntable, text = height - edges.bottom - barHeight(it.words, it.speaker) - heightOf(it.words)), Modifier.fillMaxSize()) }
            else -> VinylPlace(beside(artMaxWidth), Modifier.width(artMaxWidth).fillMaxHeight())
        }
    }

private val armMargin = CasaSpace.small

/* The record passes under the system's bar, the arm does not. */
private val WindowLayout.belowBar get() = insets.top + armMargin

/* The sheet's handle, in the middle of the window, would lie across the arm of a section that reaches as far. */
private val WindowLayout.belowHandle get() = handleTop + handleBottom + armMargin / 2

/* A turntable above the text and what stands under its arm. The turntable is one object: record, platter, plinth and arm have
   one scale, `turntable` high. */
internal class VinylColumn(val place: PrimaryPlace, val words: ColumnWords, val speaker: Boolean, val turntable: Dp)

/* Whether a window has its turntable above the text: all but one that is too low for it. */
internal val WindowLayout.vinylAbove: Boolean get() = artAbove && laptop == null && vinylColumn.turntable >= leastTurntable

private val leastTurntable = 160.dp

/* As high as a turntable that is as wide as the window. */
internal val WindowLayout.vinylInFull: Dp get() = TurntableFit(textBelow = true, end = insets.end).heightFor(width)

/* A record that is this little smaller still fills the window's width. */
private const val FILLS = 0.9f

internal fun WindowLayout.vinylFills(column: VinylColumn): Boolean = column.turntable >= vinylInFull * FILLS

/* What gives way under a turntable on a phone, one after the other, so that the record fills the width of every window: the
   second line of the title, the line with the speaker and the volume, the quality's file info, whose badge goes to the names,
   the album's own row, and the gaps. */
private val underVinyl = listOf(ColumnWords.Full to true, ColumnWords.Rows to true, ColumnWords.Rows to false, ColumnWords.Badge to false, ColumnWords.BadgeShort to false, ColumnWords.BadgeTight to false)

/* The pills stand in a column where a whole arm leaves them the height, else in a row. Then the lyrics' card gives way
   (holdsLyricsCard), then `underVinyl`, and last the turntable as a whole. The record cannot fill a wide window that is little
   higher than wide: there it is as large as the column leaves it, and nothing else gives way. It is the same whatever
   plays, so that it keeps its size from item to item. */
internal val WindowLayout.vinylColumn: VinylColumn
    get() {
        val columns = listOfNotNull(PrimaryPlace.Stack.takeIf { width < pillsBesideTitleFrom }, PrimaryPlace.StackBeside.takeIf { wordsFitBesidePills }).map { vinylColumn(it, ColumnWords.Full, speaker = true) }
        if (!compact) return (columns + vinylColumn(PrimaryPlace.PillRow, ColumnWords.Full, speaker = true)).maxBy { it.turntable }
        val rows = underVinyl.map { (words, speaker) -> vinylColumn(PrimaryPlace.PillRow, words, speaker) }
        return (columns + rows).let { all -> all.firstOrNull(::vinylFills) ?: all.last() }
    }

/* For what has more buttons than a column of pills holds, over the same turntable. */
internal val WindowLayout.vinylRow: VinylColumn
    get() {
        val turntable = vinylColumn.turntable
        val rows = underVinyl.map { (words, speaker) -> vinylColumn(PrimaryPlace.PillRow, words, speaker) }
        return (rows.firstOrNull { it.turntable + slack >= turntable } ?: rows.last()).let { VinylColumn(it.place, it.words, it.speaker, turntable) }
    }

private fun WindowLayout.vinylColumn(place: PrimaryPlace, words: ColumnWords, speaker: Boolean): VinylColumn {
    val under = armGap + pillsAndWords(place, words) + barHeight(words, speaker) + edges.bottom
    return VinylColumn(place, words, speaker, turntable = ((height - belowBar - under) / ArmEnds).coerceIn(0.dp, vinylInFull))
}

private val armGap = CasaSpace.small
