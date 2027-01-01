package com.skullpluggery.casaamp.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.toBitmap
import kotlin.math.roundToInt

/* What a hero looks like besides its picture: where its text begins and ends, as parts of its height and width, and the picture it has
   come to rest with, where that is not the card's. */
class HeroLook(val barHasBacking: Boolean, val textTop: () -> Float, val textEnd: (() -> Float)?, val picture: () -> ImageBitmap?)

/* A picture on its way between a round card and a hero, drawn over the content: at `strength` 0 it is as on the card, at 1 as `HomeHeroArt`
   draws it in the same place. Without a strength it is not there. */
@Composable
fun Modifier.heroLook(art: ImageBitmap?, look: HeroLook?, strength: () -> Float?): Modifier {
    if (art == null || look == null) return this
    val backdrop = LocalBackdrop.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val outline = remember { Path() }
    return onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        drawContent()
        val hero = strength()?.coerceIn(0f, 1f) ?: return@drawWithContent
        val area = Rect(Offset.Zero, size)
        outline.rewind()
        outline.addRoundRect(RoundRect(area, CornerRadius(size.minDimension / 2 * (1 - hero))))
        clipPath(outline) {
            cropped(art, lerp(0.5f, HERO_CROP_FROM_TOP, hero), alpha = 1f)
            look.picture()?.let { cropped(it, HERO_CROP_FROM_TOP, alpha = hero) }
            drawRect(Color.Black, alpha = HOME_HERO_DIM * hero)
            shades(area, hero, look.textTop(), look.textEnd?.invoke(), look.barHasBacking)
            melt(backdrop, origin - backdrop.origin, area, look.textTop(), look.barHasBacking, hero)
        }
    }
}

private fun DrawScope.cropped(image: ImageBitmap, fromTop: Float, alpha: Float) {
    val (width, height) = coverCrop(image.width, image.height, size.width / size.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - width) / 2, ((image.height - height) * fromTop).roundToInt()),
        srcSize = IntSize(width, height),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = alpha,
    )
}

/* The picture at `url` if a card has just shown it. */
fun pictureAtHand(context: Context, url: String?): ImageBitmap? =
    url?.let { SingletonImageLoader.get(context).memoryCache?.get(MemoryCache.Key(it))?.image?.toBitmap()?.asImageBitmap() }

suspend fun pictureFor(context: Context, url: String, box: IntSize): ImageBitmap? = load(context, url, box, baking = null)?.image?.toBitmap()?.asImageBitmap()
