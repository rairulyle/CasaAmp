package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.tv.nowplaying.coverPlace
import kotlin.math.roundToInt

/* What now playing grows out of: where the compact player and its cover are in the window, how it looks, and the pictures of
   its cover, the one it shows already first. */
@Immutable
internal class CompactPlace(val place: Rect, val cover: Rect, val color: Color, val covers: List<String>, val picture: GraphicsLayer?)

/* The outline now playing has when it is `open` that far, from 0 to 1. */
internal fun grownFrom(place: Rect, window: Size, open: Float): Rect = lerp(place, Rect(Offset.Zero, window), open)

internal fun grownShape(place: Rect, window: Size, open: Float, corner: Float): Shape = GenericShape { _, _ ->
    addRoundRect(RoundRect(grownFrom(place, window, open), CornerRadius(corner * (1f - open))))
}

/* How strong what comes, or goes, by `by` of the way is at `open`. */
internal fun comeBy(open: Float, by: Float): Float = (open / by).coerceIn(0f, 1f)

/* Where the cover is that flies from the compact player's to the player's own, which rides on the outline's upper edge. It
   is there when the player has come in, or the two would be seen beside each other. */
internal fun flyingCover(compact: Rect, place: Rect, target: Rect, window: Size, open: Float): Rect {
    val outline = grownFrom(place, window, open)
    return lerp(compact.translate(outline.topLeft - place.topLeft), target.translate(0f, outline.top), comeBy(open, CasaMotion.PLAYER_THERE_BY))
}

/* It hands over to the player's own once it is there. On the turntable that is not a cover but a record, so it goes on its
   way. */
internal fun flyingCoverAlpha(open: Float, landsOnCover: Boolean): Float {
    val there = CasaMotion.PLAYER_THERE_BY
    val (from, to) = if (landsOnCover) there to there + HAND_OVER else there / 2 to there
    return 1f - ((open - from) / (to - from)).coerceIn(0f, 1f)
}

private const val HAND_OVER = 0.15f

/* Tells the sheet of a compact player that it can grow out of. The cover inside it tells its own place through `onCover`. */
@Composable
internal fun Modifier.growsIntoPlayer(sheet: PlayerSheet?, track: NowPlaying, color: Color, cover: Rect): Modifier {
    if (sheet == null) return this
    val picture = rememberGraphicsLayer()
    var place by remember { mutableStateOf(Rect.Zero) }
    val covers = listOfNotNull(track.artUrl(ArtSize.S160), track.artUrl(ArtSize.S512))
    DisposableEffect(sheet, place, cover, color, covers) {
        val compact = CompactPlace(place, cover, color, covers, picture).takeUnless { place.isEmpty }
        sheet.compact = compact
        onDispose { if (sheet.compact === compact) sheet.compact = null }
    }
    return onGloballyPositioned { place = it.boundsInRoot() }.drawWithContent {
        picture.record { this@drawWithContent.drawContent() }
        drawLayer(picture)
    }
}

/* Where now playing has its cover, as far as one can fly there: on the turntable to the middle of the record's side. */
internal class PlayersCover(val place: (window: Size) -> Rect, val isCover: Boolean)

@Composable
internal fun playersCover(look: NowPlayingLook): PlayersCover {
    val part = coverPlace(LocalWindowLayout.current)
    return remember(part, look) {
        val isCover = look == NowPlayingLook.COVER && part != null
        PlayersCover(isCover = isCover, place = { window ->
            val side = Rect(0f, 0f, window.width * (part?.width ?: 1f), window.height * (part?.height ?: 0.5f))
            if (isCover) side else Rect(side.center, side.minDimension / 4)
        })
    }
}

/* Now playing inside its outline as that grows out of the compact player: the player rides on the outline's upper edge and
   comes in, the compact player's words go, and its cover flies to the player's. All of it follows the sheet, so also a
   finger, both ways. */
@Composable
internal fun GrownPlayer(sheet: PlayerSheet, target: PlayersCover, player: @Composable () -> Unit) {
    val grows = { sheet.from.takeIf { sheet.offset > 0f } }
    Box(
        modifier = Modifier.fillMaxSize().drawWithContent {
            if (grows() != null) sheet.compact?.let { drawRect(it.color) }
            drawContent()
        },
    ) {
        Box(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val from = grows() ?: return@graphicsLayer
                val open = 1f - sheet.offset
                translationY = grownFrom(from, size, open).top
                alpha = if (sheet.compact == null) 1f else comeBy(open, CasaMotion.PLAYER_THERE_BY)
            },
        ) { player() }
        Box(
            modifier = Modifier.fillMaxSize().drawWithContent {
                val from = grows() ?: return@drawWithContent
                val compact = sheet.compact ?: return@drawWithContent
                val open = 1f - sheet.offset
                val at = grownFrom(from, size, open)
                compact.picture?.let { picture ->
                    val gone = comeBy(open, CasaMotion.COMPACT_GONE_BY)
                    if (gone < 1f) translate(at.left, at.top) { fading(1f - gone) { drawLayer(picture) } }
                }
                drawContent()
            },
        ) { FlyingCover(sheet, target) }
    }
}

/* The layer is the page's as well, which draws it whole. */
private fun DrawScope.fading(strength: Float, draw: DrawScope.() -> Unit) {
    drawContext.canvas.saveLayer(size.toRect(), Paint().apply { alpha = strength })
    draw()
    drawContext.canvas.restore()
}

@Composable
private fun FlyingCover(sheet: PlayerSheet, target: PlayersCover) {
    if (sheet.from == null || sheet.covers) return
    val compact = sheet.compact ?: return
    val context = LocalContext.current
    val corner = CasaTheme.shapes.inBar
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val window = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                val at = flyingCover(compact.cover, sheet.from ?: compact.place, target.place(window), window, 1f - sheet.offset)
                val cover = measurable.measure(Constraints.fixed(at.width.roundToInt(), at.height.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) { cover.place(at.left.roundToInt(), at.top.roundToInt()) }
            }
            .graphicsLayer {
                val open = 1f - sheet.offset
                alpha = flyingCoverAlpha(open, target.isCover)
                shape = GenericShape { size, _ -> addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner.topStart.toPx(size, this@graphicsLayer) * (1f - comeBy(open, CasaMotion.PLAYER_THERE_BY))))) }
                clip = true
            },
    ) {
        /* The small one is at hand; the larger one comes over it. Asked for at its own size, not at the one it has now. */
        compact.covers.forEach { url ->
            AsyncImage(
                model = remember(url) { ImageRequest.Builder(context).data(url).size(ArtSize.S512.px).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
