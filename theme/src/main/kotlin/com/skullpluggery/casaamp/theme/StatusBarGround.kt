package com.skullpluggery.casaamp.theme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/* The luminance from which the system's dark icons read better than its white ones. The dark ones are see-through, so that is more
   than where black would. */
internal const val BRIGHT_FROM = 0.24f

private const val ROWS = 100
private const val COLUMNS = 60
private const val LOOKS_DOWN = 8
private const val GAMMA = 2.2f

/* What the unshaded picture of a page is like under the system's status bar, and whether it is there. */
internal class GroundPicture(val bright: () -> Boolean, val there: () -> Boolean)

@Stable
class StatusBarGround {
    private val pictures = mutableStateListOf<GroundPicture>()

    /* There are two only while one page takes another's place: with both bright the icons stay as they are in between. */
    val bright: Boolean get() = pictures.filter { it.bright() }.let { bright -> bright.size > 1 || bright.any { it.there() } }

    internal fun add(picture: GroundPicture) {
        pictures += picture
    }

    internal fun remove(picture: GroundPicture) {
        pictures -= picture
    }
}

val LocalStatusBarGround = staticCompositionLocalOf { StatusBarGround() }

internal fun isBright(luminance: Float?): Boolean = luminance != null && luminance > BRIGHT_FROM

/* The mean luminance of each of ROWS rows of a picture at its sides, where the icons are. */
internal fun rowLights(width: Int, height: Int, readRow: (y: Int, into: IntArray) -> Unit): FloatArray {
    val row = IntArray(width)
    val columns = (0 until COLUMNS).map { it * width / COLUMNS }.filter { it < width / 3 || it >= width - width / 3 }
    return FloatArray(ROWS) { i ->
        readRow(i * height / ROWS, row)
        columns.map { Color(row[it]).luminance() }.average().toFloat()
    }
}

/* The mean luminance under a bar that reaches down to `bar` over a hero `height` tall and scrolled by `scrolled`, whose picture has gone
   up by `pictureScrolled`, all in pixels. `cropped` is the part of the picture's height that the hero shows, and `shadeAt` what darkens it
   at a part of the hero's height. Null where the hero is not under all of the bar. */
internal fun lightUnder(bar: Float, height: Float, scrolled: Float, pictureScrolled: Float, rows: FloatArray, cropped: Float, shadeAt: (Float) -> Float): Float? {
    if (bar <= 0f || height - scrolled < bar) return null
    return List(LOOKS_DOWN) { (it + 0.5f) / LOOKS_DOWN * bar }.map { y ->
        val row = (1f - cropped) / 2 + (y + pictureScrolled) / height * cropped
        rows[(row * rows.size).toInt().coerceIn(rows.indices)] * (1f - shadeAt((y + scrolled) / height)).pow(GAMMA)
    }.average().toFloat()
}

private class Lights(val rows: FloatArray, val aspect: Float)

private fun Bitmap.lights(top: Int, left: Int, size: IntSize, dim: Float = 1f): Lights {
    val rows = rowLights(size.width, size.height) { y, into -> getPixels(into, 0, size.width, left, top + y, size.width, 1) }
    return Lights(FloatArray(rows.size) { rows[it] * dim }, size.width.toFloat() / size.height)
}

/* The card's picture as it stands in for the hero's own: cropped alike, and dimmed. */
private fun lightsOfCard(card: ImageBitmap, box: IntSize): Lights {
    val bitmap = card.readable()
    val (width, height) = coverCrop(bitmap.width, bitmap.height, box.width.toFloat() / box.height)
    return bitmap.lights(((bitmap.height - height) * HERO_CROP_FROM_TOP).roundToInt(), (bitmap.width - width) / 2, IntSize(width, height), dim = (1 - HOME_HERO_DIM).pow(GAMMA))
}

/* Has the status bar told what is under it: the picture that `pictures` rests on, or `card`'s until there is one. */
@Composable
internal fun UnderStatusBar(
    pictures: HeroPictures,
    card: ImageBitmap?,
    box: IntSize,
    there: () -> Boolean,
    height: () -> Float,
    scrolled: () -> Float,
    pictureScrolled: () -> Float,
    aspect: () -> Float,
    shadeAt: (Float) -> Float,
) {
    val ground = LocalStatusBarGround.current
    val bar by rememberUpdatedState(WindowInsets.statusBars.getTop(LocalDensity.current).toFloat())
    val image = pictures.resting.shown
    val standIn = card.takeIf { image == null && box != IntSize.Zero }
    val lights by produceState<Lights?>(null, image, standIn, box.takeIf { standIn != null }) {
        val next = withContext(Dispatchers.Default) {
            image?.readable()?.let { it.lights(top = 0, left = 0, IntSize(it.width, it.height)) } ?: standIn?.let { lightsOfCard(it, box) }
        }
        /* The next picture counts once it has wiped in halfway. */
        snapshotFlow { pictures.resting.progress >= 0.5f }.first { it }
        value = next
    }
    val light by rememberUpdatedState {
        lights?.let { lightUnder(bar, height(), scrolled(), pictureScrolled(), it.rows, cropped = (it.aspect / aspect()).coerceAtMost(1f), shadeAt) }
    }
    val present by rememberUpdatedState(there)
    DisposableEffect(ground) {
        val picture = GroundPicture(bright = { isBright(light()) }, there = { present() })
        ground.add(picture)
        onDispose { ground.remove(picture) }
    }
}
