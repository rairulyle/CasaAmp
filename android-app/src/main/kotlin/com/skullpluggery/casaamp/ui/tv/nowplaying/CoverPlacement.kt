package com.skullpluggery.casaamp.ui.tv.nowplaying

import com.skullpluggery.casaamp.theme.COVER_AS_GOOD_AS_GONE
import com.skullpluggery.casaamp.theme.CoverPlace
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* Where the Cover look puts the artwork on a touch screen: from the window's top corner over the whole width above the
   text, or the whole height beside it, up to where the text's own part starts; at a fold, over the first half. Null where
   the window is too small for more than the text, which then stands on the blurred artwork alone. The lyrics' card does not
   change it: the text it lifts then stands over the cover's end, which is melted away there, so the cover keeps its size
   from track to track. */
internal fun coverPlace(layout: WindowLayout): CoverPlace? = when {
    layout.laptop != null -> CoverPlace(width = 1f, height = layout.laptop.start / layout.height)
    layout.book != null -> CoverPlace(width = layout.book.start / layout.width, height = 1f)
    !layout.artShown -> null
    layout.artAbove -> CoverPlace(
        width = 1f,
        height = minOf(layout.withoutLyricsCard.coverBottom, layout.coverBottom / (1 - COVER_AS_GOOD_AS_GONE)) / layout.height,
    )
    else -> CoverPlace(width = layout.artMaxWidth / layout.width, height = 1f)
}

private val WindowLayout.coverBottom get() = artMaxHeight + textEdges.top
