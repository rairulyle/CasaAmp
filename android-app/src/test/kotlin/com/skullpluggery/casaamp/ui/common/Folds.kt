package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/* Samsung's foldables of 2026 at 480 dpi, their windows as the system reports them. Fold8: 1248 x 1972 and 2448 x 1848 px, the
   inner display wider than high. Fold8 Ultra: 1080 x 2520 and 2256 x 2504 px, higher than wide, also at 420 dpi. Under a
   camera the system's bar is up to 45 dp high; an inner display on its side has the camera at an edge. */
internal object Folds {
    private val underCamera = Edges(top = 45.dp, bottom = 24.dp)
    private val cameraAtTheSide = Edges(start = 45.dp, top = 24.dp, bottom = 24.dp)

    val cover = window(416.dp, 657.dp)
    val coverSideways = window(657.dp, 416.dp, cameraAtTheSide)
    val wide = window(816.dp, 616.dp)
    val upright = window(616.dp, 816.dp, cameraAtTheSide)
    val book = wide.halfOpen(upright = true)
    val laptop = upright.halfOpen(upright = false)

    val ultraCover = window(360.dp, 840.dp)
    val ultraUpright = window(752.dp, 835.dp)
    val ultraUprightSmaller = window(859.dp, 954.dp)
    val ultraWide = window(835.dp, 752.dp, cameraAtTheSide)
    val ultraBook = ultraUpright.halfOpen(upright = true)

    /* With the display size at 540 and at 420 dpi. */
    val fold8AtOtherSizes = listOf(
        window(370.dp, 584.dp), window(725.dp, 547.dp), window(547.dp, 725.dp, cameraAtTheSide), window(725.dp, 547.dp).halfOpen(upright = true), window(547.dp, 725.dp, cameraAtTheSide).halfOpen(upright = false),
        window(475.dp, 751.dp), window(933.dp, 704.dp), window(704.dp, 933.dp, cameraAtTheSide), window(933.dp, 704.dp).halfOpen(upright = true), window(704.dp, 933.dp, cameraAtTheSide).halfOpen(upright = false),
    )

    val fold8 = listOf(cover, coverSideways, wide, upright, book, laptop)
    val ultra = listOf(ultraCover, ultraUpright, ultraUprightSmaller, ultraWide, ultraBook)

    private fun window(width: Dp, height: Dp, insets: Edges = underCamera) = WindowLayout(width, height, television = false, insets = insets)

    private fun WindowLayout.halfOpen(upright: Boolean) = copy(hinge = ((if (upright) width else height) / 2).let { Hinge(upright, it, it) })
}
