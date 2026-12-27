package com.skullpluggery.casaamp.ui.tv.library

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.skullpluggery.casaamp.ui.common.LIBRARY_COLUMNS

/* The card above or below in the same column, or the nearest where that row is shorter; null where no row is loaded. */
internal fun cardBeside(index: Int, up: Boolean, lead: Int, count: Int): Int? {
    val row = (lead + index) / LIBRARY_COLUMNS
    val lastRow = (lead + count - 1) / LIBRARY_COLUMNS
    return when {
        up -> (index - LIBRARY_COLUMNS).coerceAtLeast(0).takeIf { row > 0 }
        else -> (index + LIBRARY_COLUMNS).coerceAtMost(count - 1).takeIf { row < lastRow }
    }
}

/* Compose's own search lays out only a card or two past the edge: it lands in another column, or finds nothing and
   leaves the grid when keys come faster than the grid scrolls. `onStep` says whether it dealt with the key. */
internal fun Modifier.stepsRows(onStep: (up: Boolean) -> Boolean): Modifier = onKeyEvent { event ->
    when {
        event.type != KeyEventType.KeyDown -> false
        event.key == Key.DirectionUp -> onStep(true)
        event.key == Key.DirectionDown -> onStep(false)
        else -> false
    }
}

/* Scrolls just far enough for `row` to be laid out, so that it can take focus; focus then scrolls it into place. Every
   row from the first card's to the last card's is as tall as any other. */
internal fun LazyGridState.layOutRow(row: Int, cardType: Any) {
    val info = layoutInfo
    val card = info.visibleItemsInfo.firstOrNull { it.contentType == cardType } ?: return
    val top = card.offset.y + (row - card.row) * (card.size.height + info.mainAxisItemSpacing)
    val bottom = top + card.size.height
    when {
        bottom <= info.viewportStartOffset -> dispatchRawDelta(bottom - info.viewportStartOffset - 1f)
        top >= info.viewportEndOffset -> dispatchRawDelta(top - info.viewportEndOffset + 1f)
    }
}
