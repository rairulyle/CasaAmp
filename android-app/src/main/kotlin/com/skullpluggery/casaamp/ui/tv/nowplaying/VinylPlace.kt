package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.theme.heightFor
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.besideDeck

/* The section that the turntable fills, up to the window's edges and to the text, and how. */
internal class VinylPlace(val fit: TurntableFit, val modifier: Modifier)

/* The lyrics' card stands under the text, so a turntable beside the text keeps its size; one above gives up some of the card's
   room where it needs it. */
internal val WindowLayout.vinylPlace: VinylPlace
    get() {
        fun beside(section: Dp) = TurntableFit(textBelow = false, top = if (section > width / 2 - handleLength / 2) belowHandle else belowBar, bottom = if (television) 0.dp else armMargin)
        return when {
            deckInHalf -> VinylPlace(beside(width / 2), Modifier.padding(end = besideDeck).width(width / 2).fillMaxHeight())
            laptop != null -> VinylPlace(fitAbove.copy(bottom = armMargin), Modifier.fillMaxSize())
            book != null -> VinylPlace(beside(book.start), Modifier.fillMaxSize())
            artAbove -> VinylPlace(fitAbove, Modifier.fillMaxWidth().height(vinylHeight))
            else -> VinylPlace(beside(artMaxWidth), Modifier.width(artMaxWidth).fillMaxHeight())
        }
    }

private val armMargin = CasaSpace.small

/* The record passes under the system's bar, the arm does not. */
private val WindowLayout.belowBar get() = insets.top + armMargin

/* The sheet's handle, in the middle of the window, would lie across the arm of a section that reaches as far. */
private val WindowLayout.belowHandle get() = handleTop + handleBottom + armMargin / 2

/* The arm takes half of the gap between the section and the column. */
private val WindowLayout.fitAbove get() = TurntableFit(textBelow = true, top = belowBar, end = insets.end, bottom = armMargin - CasaSpace.medium)

/* The least height, from the window's top edge, in which a turntable above the text is as large as the width allows. */
internal val WindowLayout.vinylInFull: Dp get() = fitAbove.heightFor(width)

internal val WindowLayout.vinylHeight: Dp get() = vinylOverPills ?: (artMaxHeight + edges.top - turntableGives)

/* What the column under it has besides `columnRoom`. */
internal val WindowLayout.turntableLeaves: Dp get() = if (artAbove && laptop == null) artMaxHeight + edges.top - vinylHeight else 0.dp
