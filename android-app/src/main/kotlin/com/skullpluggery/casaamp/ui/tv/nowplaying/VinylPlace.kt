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
import com.skullpluggery.casaamp.theme.RunsOff
import com.skullpluggery.casaamp.theme.TurntableFit
import com.skullpluggery.casaamp.theme.heightFor
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* Between the window's edges and those of the plinth that end inside it. */
private val aroundPlinth = 12.dp

/* What a turntable that fills the left half leaves before the text's own margin, for its shadow. */
private val besideDeck = 14.dp

/* The turntable's room and how it stands there. It runs off the window on one side only, away from the text: over the top
   where the text is under it, else over the start. */
internal class VinylPlace(val fit: TurntableFit, val modifier: Modifier)

/* The lyrics' card stands under the text, so a turntable beside the text keeps its size; one above may give up some of the card's room. */
internal val WindowLayout.vinylPlace: VinylPlace
    get() {
        val beside = TurntableFit(RunsOff.START, start = insets.start, top = maxOf(aroundPlinth, insets.top - aroundPlinth), bottom = aroundPlinth)
        return when {
            deckInHalf -> VinylPlace(beside, Modifier.padding(end = besideDeck).width(width / 2).fillMaxHeight())
            laptop != null -> VinylPlace(fitAbove.copy(bottom = aroundPlinth), Modifier.fillMaxSize())
            book != null -> VinylPlace(beside.copy(end = aroundPlinth), Modifier.fillMaxSize())
            artAbove -> VinylPlace(fitAbove, Modifier.fillMaxWidth().height(vinylHeight))
            else -> VinylPlace(beside, Modifier.width(artMaxWidth).fillMaxHeight())
        }
    }

/* The system's bar lies over the plinth, and the arm starts under it. */
private val WindowLayout.fitAbove
    get() = TurntableFit(RunsOff.TOP, start = maxOf(aroundPlinth, insets.start), top = insets.top + CasaSpace.small, end = maxOf(aroundPlinth, insets.end))

/* What a turntable above the text would take without pills to make room for, from the window's top edge. */
internal val WindowLayout.vinylWanted: Dp get() = minOf(fitAbove.heightFor(width), artMaxHeight + edges.top - turntableGives)

internal val WindowLayout.vinylHeight: Dp get() = vinylOverPills ?: vinylWanted

/* What the column under it has besides `columnRoom`. */
internal val WindowLayout.turntableLeaves: Dp get() = if (artAbove && laptop == null) artMaxHeight + edges.top - vinylHeight else 0.dp
