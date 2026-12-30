package com.skullpluggery.casaamp.core.layout

/* How the compact player and the destinations stand: as two bars at the bottom, one over the other, or as one bar that
   carries both. */
enum class BarArrangement { TWO_AT_BOTTOM, ONE_AT_BOTTOM, ONE_AT_TOP }

/* From here on a window has room for both beside each other. */
const val ONE_BAR_FROM = 600f

/* Lower than this a window has no height for a bar at the bottom besides what stands at its top; from this width on, one row
   at the top holds all of it. */
private const val LOW_BELOW = 480f
private const val ONE_ROW_FROM = 760f

/* `width` and `height` are the window's, in dp. A television's bar is at the top, a remote's Up away from every page, and
   clear of the shelves. In a half-open book one bar would lie across the fold. */
fun barArrangement(width: Float, height: Float, television: Boolean, book: Boolean): BarArrangement = when {
    television -> BarArrangement.ONE_AT_TOP
    book || width < ONE_BAR_FROM -> BarArrangement.TWO_AT_BOTTOM
    height < LOW_BELOW && width >= ONE_ROW_FROM -> BarArrangement.ONE_AT_TOP
    else -> BarArrangement.ONE_AT_BOTTOM
}
