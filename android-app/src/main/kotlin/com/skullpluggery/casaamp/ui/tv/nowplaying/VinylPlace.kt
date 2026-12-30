/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/customize/DiscCover.kt and DiscCoverStack.kt in the same directory
 * (where the record starts under the window's top edge in a narrow and in a wide window), licensed under the GNU General
 * Public License, version 3. Changed for CasaAmp: only above the text.
 */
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
import com.skullpluggery.casaamp.theme.TURNTABLE_ASPECT
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* From here up the window is wide enough for the whole record above the text, its spindle in the middle. */
private val centredFrom = 600.dp

/* Between the system's bar and a whole record above the text: the sheet's handle stands there, over the record's middle. */
private val handleClearance = CasaSpace.medium

/* Clear of the system's bars, and of the window's edges where there are none. */
private val leastMargin = CasaSpace.medium
private val slabMargin = CasaSpace.small

/* How the turntable stands in the artwork's place: bare on the backdrop. */
internal class VinylPlace(val bare: Boolean, val centred: Boolean, val modifier: Modifier)

/* The lyrics' card stands under the text, so a turntable beside the text keeps its size; one above gives up the card's room.
   Where the text stands at the right the record runs off to the left, as it does above the text in a narrow window. On a TV,
   without bars to keep clear of, the record is as high as the window, as in Mochy's wide one. */
internal val WindowLayout.vinylPlace: VinylPlace
    get() {
        val clear = Edges(insets.start, maxOf(insets.top, leastMargin), maxOf(insets.end, slabMargin), maxOf(withoutLyricsCard.insets.bottom, leastMargin))
        val wide = width >= centredFrom
        return when {
            deckToEdges -> bare(centred = false, Modifier.fillMaxHeight().aspectRatio(TURNTABLE_ASPECT, matchHeightConstraintsFirst = true))
            laptop != null -> bare(centred = wide, Modifier.fillMaxSize().padding(start = clear.start, top = vinylTop, end = clear.end, bottom = leastMargin))
            book != null -> bare(centred = false, Modifier.fillMaxSize().padding(start = clear.start, top = clear.top, end = leastMargin, bottom = clear.bottom))
            artAbove -> bare(centred = wide, Modifier.padding(start = clear.start, top = vinylTop, end = clear.end).fillMaxWidth().height(vinylHeight))
            else -> bare(centred = false, Modifier.padding(start = clear.start, top = clear.top, bottom = clear.bottom).widthIn(max = artMaxWidth).aspectRatio(BARE_TURNTABLE_ASPECT, matchHeightConstraintsFirst = true))
        }
    }

private fun bare(centred: Boolean, modifier: Modifier) = VinylPlace(bare = true, centred, modifier)

/* The column under it was given what is left below the margin that text keeps. A stack of pills takes some of its room. */
internal val WindowLayout.vinylHeight: Dp get() = (artOverPills ?: artMaxHeight) + edges.top - vinylTop

/* Above the text, as Mochy places it: a record that runs off the side starts at the window's own edge, so that the handle
   lies among its grooves and not across its rim, and a whole one starts under the handle. */
internal val WindowLayout.vinylTop: Dp get() = if (width >= centredFrom) insets.top + handleClearance else 0.dp
