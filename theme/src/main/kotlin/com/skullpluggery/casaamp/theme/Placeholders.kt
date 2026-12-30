package com.skullpluggery.casaamp.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.skullpluggery.casaamp.core.image.Placeholder

/* Of the side of the picture that is missing. */
const val PLACEHOLDER_ICON = 0.4f

val Placeholder.icon: AppIcon
    get() = when (this) {
        Placeholder.ARTIST -> AppIcons.MissingArtist
        Placeholder.ALBUM -> AppIcons.MissingAlbum
        Placeholder.MUSIC -> AppIcons.MissingMusic
        Placeholder.PLAYLIST -> AppIcons.MissingPlaylist
        Placeholder.RADIO -> AppIcons.MissingRadio
        Placeholder.AUDIOBOOK -> AppIcons.MissingAudiobook
        Placeholder.PODCAST -> AppIcons.MissingPodcast
    }

/* In the middle of `area`, as large as `fraction` of its shorter side. */
internal fun DrawScope.drawPlaceholderIcon(missing: Placeholder, area: Rect, fraction: Float, color: Color) {
    val side = area.minDimension * fraction
    val corner = area.center - Offset(side / 2, side / 2)
    translate(corner.x, corner.y) {
        scale(side / ICON_GRID, pivot = Offset.Zero) { missing.icon.fills.forEach { drawPath(it, color) } }
    }
}
