package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.theme.BARE_TURNTABLE_ASPECT
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* From here up the window is wide enough for the whole record above the text, its spindle in the middle. */
private val centredFrom = 600.dp

/* Clear of the system's bars, and of the window's edges where there are none. */
private val leastMargin = CasaSpace.medium
private val slabMargin = CasaSpace.small

/* How the turntable stands in the artwork's place: on its plinth on a TV, else bare on the backdrop. */
internal class VinylPlace(val bare: Boolean, val centred: Boolean, val modifier: Modifier)

/* The lyrics' card stands under the text, so a turntable beside the text keeps its size; one above gives up the card's room.
   Where the text stands at the right the record runs off to the left, as it does above the text in a narrow window. */
internal val WindowLayout.vinylPlace: VinylPlace
    get() {
        val clear = Edges(insets.start, maxOf(insets.top, leastMargin), maxOf(insets.end, slabMargin), maxOf(withoutLyricsCard.insets.bottom, leastMargin))
        val wide = width >= centredFrom
        return when {
            deckToEdges -> VinylPlace(bare = false, centred = false, Modifier.fillMaxHeight())
            laptop != null -> bare(centred = wide, Modifier.fillMaxSize().padding(start = clear.start, top = clear.top, end = clear.end, bottom = leastMargin))
            book != null -> bare(centred = false, Modifier.fillMaxSize().padding(start = clear.start, top = clear.top, end = leastMargin, bottom = clear.bottom))
            artAbove -> bare(centred = wide, Modifier.padding(start = clear.start, top = clear.top, end = clear.end).fillMaxWidth().height(vinylHeight))
            else -> bare(centred = false, Modifier.padding(start = clear.start, top = clear.top, bottom = clear.bottom).widthIn(max = artMaxWidth).aspectRatio(BARE_TURNTABLE_ASPECT, matchHeightConstraintsFirst = true))
        }
    }

private fun bare(centred: Boolean, modifier: Modifier) = VinylPlace(bare = true, centred, modifier)

/* The column under it was given what is left below the margin that text keeps. A stack of pills takes some of its room. */
internal val WindowLayout.vinylHeight: Dp get() = (artOverPills ?: artMaxHeight) + (edges.top - maxOf(insets.top, leastMargin)).coerceAtLeast(0.dp)
