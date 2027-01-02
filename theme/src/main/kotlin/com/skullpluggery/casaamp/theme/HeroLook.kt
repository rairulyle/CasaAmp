package com.skullpluggery.casaamp.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ComposeShader
import android.graphics.Matrix
import android.graphics.PorterDuff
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/* What a hero looks like besides the card's picture: where its text begins and ends, as parts of its height and width, the same picture
   as large as the hero (`sharp`) and as soft as it gets there (`soft`), and what the hero shows instead where that is another one. */
class HeroLook(val barHasBacking: Boolean, val shadedTop: Boolean, val textTop: () -> Float, val textEnd: (() -> Float)?, val sharp: () -> ImageBitmap?, val soft: () -> ImageBitmap?, val instead: () -> HeroPictures?)

/* A picture on its way between a round card and a hero, drawn over the content: at `strength` 0 it is as on the card, at 1 as `HomeHeroArt`
   draws it in the same place. All that makes the one the other comes and goes with that, or it would be seen to switch on at the end.
   Without a strength, which is asked for with the picture's width, it is not there. */
@Composable
fun Modifier.heroLook(art: ImageBitmap?, look: HeroLook?, strength: (width: Float) -> Float?): Modifier {
    if (art == null || look == null) return this
    val backdrop = LocalBackdrop.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val outline = remember { Path() }
    return onGloballyPositioned { origin = it.positionInRoot() }.drawWithContent {
        drawContent()
        val hero = strength(size.width)?.coerceIn(0f, 1f) ?: return@drawWithContent
        val area = Rect(Offset.Zero, size)
        outline.rewind()
        outline.addRoundRect(RoundRect(area, CornerRadius(size.minDimension / 2 * (1 - hero))))
        clipPath(outline) {
            val fromTop = lerp(0.5f, HERO_CROP_FROM_TOP, hero)
            cropped(art, fromTop)
            look.sharp()?.let { cropped(it, fromTop, alpha = hero) }
            look.soft()?.let { soft(it, fromTop, look.shadedTop, strength = hero) }
            drawRect(Color.Black, alpha = HOME_HERO_DIM * hero)
            look.instead()?.resting?.let { instead(it, area, strength = hero) }
            shades(area, hero, look.textTop(), look.textEnd?.invoke(), look.barHasBacking, look.shadedTop)
            melt(backdrop, origin - backdrop.origin, area, look.textTop(), look.barHasBacking, hero)
        }
    }
}

/* Where all of a picture is that covers the whole of this, to a part of a pixel: rounded, it would tremble as it grows. */
private fun DrawScope.covering(image: ImageBitmap, fromTop: Float): Rect {
    val scale = maxOf(size.width / image.width, size.height / image.height)
    val whole = Size(image.width * scale, image.height * scale)
    return Rect(Offset((size.width - whole.width) / 2, (size.height - whole.height) * fromTop), whole)
}

private fun placed(image: ImageBitmap, at: Rect) = ImageShader(image).apply {
    setLocalMatrix(Matrix().apply {
        setScale(at.width / image.width, at.height / image.height)
        postTranslate(at.left, at.top)
    })
}

private fun DrawScope.cropped(image: ImageBitmap, fromTop: Float, alpha: Float = 1f) =
    drawRect(ShaderBrush(placed(image, covering(image, fromTop))), alpha = alpha)

private fun DrawScope.soft(image: ImageBitmap, fromTop: Float, shadedTop: Boolean, strength: Float) =
    drawRect(ShaderBrush(ComposeShader(placed(image, covering(image, fromTop)), softnessDown(Rect(Offset.Zero, size), shadedTop), PorterDuff.Mode.DST_IN)), alpha = strength)

private fun DrawScope.instead(pictures: Wipe<ImageBitmap>, area: Rect, strength: Float) {
    if (strength <= 0f) return
    drawContext.canvas.saveLayer(area, Paint().apply { alpha = strength })
    drawWipe(pictures.leaving, pictures.shown, pictures.progress, area)
    drawContext.canvas.restore()
}

/* A picture as a card shows it can be one whose pixels only the graphics chip has. */
internal fun ImageBitmap.readable(): Bitmap = asAndroidBitmap().let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }

/* The card's picture as soft as a hero of this `aspect` has it at its ends. */
suspend fun softPicture(picture: ImageBitmap, aspect: Float): ImageBitmap = withContext(Dispatchers.Default) {
    val bitmap = picture.readable()
    val argb = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    val soft = softWhole(Pixels(argb, bitmap.width, bitmap.height), aspect)
    Bitmap.createBitmap(soft.argb, soft.width, soft.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/* The picture at `url` if a card has just shown it. */
fun pictureAtHand(context: Context, url: String?): ImageBitmap? =
    url?.let { SingletonImageLoader.get(context).memoryCache?.get(MemoryCache.Key(it))?.image?.toBitmap()?.asImageBitmap() }

suspend fun pictureFor(context: Context, url: String, box: IntSize): ImageBitmap? = load(context, url, box, baking = null)?.image?.toBitmap()?.asImageBitmap()
