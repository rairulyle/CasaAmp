package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import com.skullpluggery.casaamp.theme.placeIn
import com.skullpluggery.casaamp.ui.common.WindowLayout

/* The turntable's section, in the window's dp. */
internal fun WindowLayout.vinylRoom() = when {
    deckInHalf -> Size(width.value / 2, height.value)
    laptop != null -> Size(width.value, laptop.start.value)
    book != null -> Size(book.start.value, height.value)
    artAbove -> Size(width.value, height.value)
    else -> Size(artMaxWidth.value, height.value)
}

internal fun WindowLayout.vinylArm(): Rect = vinylPlace.fit.placeIn(vinylRoom(), Density(1f)).arm
