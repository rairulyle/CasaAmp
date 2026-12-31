package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.core.image.ArtSize
import com.skullpluggery.casaamp.core.image.placeholder
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CoverLook
import com.skullpluggery.casaamp.theme.CoverPictures
import com.skullpluggery.casaamp.theme.TravelingCover
import com.skullpluggery.casaamp.theme.barOutline
import com.skullpluggery.casaamp.theme.barSurface
import com.skullpluggery.casaamp.theme.rememberCoverPictures
import com.skullpluggery.casaamp.ui.common.SCRUBBED_MILLIS
import com.skullpluggery.casaamp.ui.common.Scrubbed
import com.skullpluggery.casaamp.ui.common.linear
import com.skullpluggery.casaamp.ui.common.rememberScrubbed
import com.skullpluggery.casaamp.ui.common.scrubbedBounds
import kotlin.math.roundToInt

/* Where the compact player's cover lands in now playing, in the window, and how it looks there. */
@Immutable
internal class CoverLanding(val place: Rect, val look: CoverLook)

private enum class Grown { Player, Cover }

/* The compact player becoming now playing: one container, which is the bar at first and the window in the end, and one cover
   in it. The sheet says how far that is, under a finger as on its own. */
@Stable
internal class PlayerGrowth(val shared: SharedTransitionScope, private val sheet: PlayerSheet, private val change: Scrubbed, val pictures: CoverPictures) {
    val open: Float get() = change.far
    val moving: Boolean get() = change.moving && sheet.from != null

    /* The bar's color, from the music and not from the page under now playing. */
    var surface by mutableStateOf(Color.Transparent)
    var outline by mutableStateOf<Color?>(null)

    /* Now playing is there to hold the surface that both stand on. */
    val holdsSurface: Boolean get() = moving && !sheet.gone
    var landing by mutableStateOf<CoverLanding?>(null)

    /* The compact player's cover and the bar it stands on, in the window. */
    var cover by mutableStateOf(Rect.Zero)
    val compact: Rect? get() = sheet.compact
    var window by mutableFloatStateOf(0f)

    /* The container on its way, where the platform has it: not always as far as `open`. */
    var container by mutableStateOf(Rect.Zero)
        private set

    private val config = object : SharedTransitionScope.SharedContentConfig {
        override val SharedTransitionScope.SharedContentState.isEnabled: Boolean get() = sheet.from != null
    }

    /* The platform's transition knows only straight ways: this one has a bend. */
    private val path = BoundsTransform { from, to ->
        val bar = compact ?: return@BoundsTransform linear()
        val opens = change.toThere
        keyframes {
            durationMillis = SCRUBBED_MILLIS
            val bend = coverAt(if (opens) from else to, if (opens) to else from, bar, COVER_KEEPS_IN)
            bend at (SCRUBBED_MILLIS * if (opens) COVER_KEEPS_IN else 1f - COVER_KEEPS_IN).roundToInt()
        }
    }

    val inFront: Boolean get() = sheet.inFront

    fun involves(player: Boolean): Boolean = change.involves(there = player)

    @Composable
    fun Modifier.container(player: Boolean): Modifier = if (!involves(player)) this else with(shared) {
        sharedBounds(
            rememberSharedContentState(Grown.Player, config),
            change.side(there = player),
            enter = EnterTransition.None,
            exit = ExitTransition.None,
            boundsTransform = scrubbedBounds,
            resizeMode = ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            zIndexInOverlay = if (player) 0f else 1f,
            clipInOverlayDuringTransition = CasaTheme.shapes.bar.let { remember(it) { GrowingClip(it, { open }) { bounds -> container = bounds } } },
        )
    }

    @Composable
    fun Modifier.cover(player: Boolean): Modifier = with(shared) {
        sharedElement(rememberSharedContentState(Grown.Cover, config), change.side(there = player), boundsTransform = path, zIndexInOverlay = 2f)
    }
}

private class GrowingClip(private val corner: RoundedCornerShape, private val open: () -> Float, private val shown: (Rect) -> Unit) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(sharedContentState: SharedTransitionScope.SharedContentState, bounds: Rect, layoutDirection: LayoutDirection, density: Density): Path = path.apply {
        rewind()
        shown(bounds)
        addRoundRect(RoundRect(bounds, CornerRadius(corner.topStart.toPx(bounds.size, density) * (1f - open()))))
    }
}

internal val LocalPlayerGrowth = staticCompositionLocalOf<PlayerGrowth?> { null }

/* Around the pages with their bars and the sheet over them. */
@Composable
fun PlayerGrows(sheet: PlayerSheet, track: NowPlaying?, content: @Composable () -> Unit) {
    val change = rememberScrubbed(sheet::setsOut) { 1f - sheet.offset }
    /* The compact player keeps its cover while it leaves. */
    var last by remember { mutableStateOf(track) }
    if (track != null) last = track
    val pictures = rememberCoverPictures(last?.artUrl(ArtSize.S160), last?.artUrl(ArtSize.S512), last?.artUrl(ArtSize.S1024), last?.playingItem.placeholder)
    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val growth = remember(this, sheet, change, pictures) { PlayerGrowth(this, sheet, change, pictures) }
        CompositionLocalProvider(LocalPlayerGrowth provides growth) { Box(modifier = Modifier.fillMaxSize().onSizeChanged { growth.window = it.width.toFloat() }) { content() } }
    }
}

/* How much of the compact player's words, buttons and destinations is left, and how much of now playing has come: the first
   are gone before the second begins, so that no two of them are ever seen over each other. */
internal fun compactLeft(open: Float): Float = 1f - (open / CasaMotion.COMPACT_GONE_BY).coerceIn(0f, 1f)

internal fun playerCome(open: Float): Float = ((open - CasaMotion.PLAYER_COMES_FROM) / (1f - CasaMotion.PLAYER_COMES_FROM)).coerceIn(0f, 1f)

/* On the bar with the compact player: what now playing grows out of. */
@Composable
internal fun Modifier.barWithPlayer(sheet: PlayerSheet?, hasPlayer: Boolean): Modifier {
    val growth = LocalPlayerGrowth.current
    if (growth == null || sheet == null) return barSurface()
    var place by remember { mutableStateOf(Rect.Zero) }
    val color = CasaTheme.colors.barSurface
    val outline = CasaTheme.colors.barOutline
    SideEffect {
        growth.surface = color
        growth.outline = outline
    }
    DisposableEffect(sheet, place, hasPlayer) {
        val compact = place.takeUnless { it.isEmpty || !hasPlayer }
        sheet.compact = compact
        onDispose { if (sheet.compact === compact) sheet.compact = null }
    }
    val container = with(growth) { onGloballyPositioned { place = it.boundsInRoot() }.container(player = false) }
    /* On its way the container under it has the surface. */
    return container.graphicsLayer { alpha = if (growth.moving) compactLeft(growth.open) else 1f }.then(if (growth.holdsSurface) Modifier else Modifier.barSurface())
}

/* The page shows through a bar a little, and not through what grows over it. */
private const val SOLID_BY = 0.04f

/* The container's own color, the bar's: as strong as there at first, and soon opaque. The bar's outline stays around it and
   goes as it becomes the window. */
@Composable
internal fun Modifier.barColored(growth: PlayerGrowth): Modifier {
    val corner = CasaTheme.shapes.bar.topStart
    return drawWithContent {
        if (growth.moving) growth.surface.let { drawRect(it.copy(alpha = lerp(it.alpha, 1f, (growth.open / SOLID_BY).coerceAtMost(1f)))) }
        drawContent()
        val outline = growth.outline
        val container = growth.container
        if (growth.moving && outline != null && !container.isEmpty) {
            /* It is drawn at the window's size and shown at the container's. */
            val shown = container.width / size.width
            val line = CasaSpace.hairline.toPx() / shown
            val round = CornerRadius((corner.toPx(container.size, this) * (1f - growth.open) / shown - line / 2).coerceAtLeast(0f))
            drawRoundRect(outline, Offset(line / 2, line / 2), Size(size.width - line, container.height / shown - line), round, Stroke(line), alpha = 1f - growth.open)
        }
    }
}

/* In the place of the compact player's cover: the one that travels, drawn at rest too. `alone` is for a player that grows into
   nothing. */
@Composable
internal fun BoxScope.CompactCover(alone: @Composable () -> Unit) {
    val growth = LocalPlayerGrowth.current ?: return alone()
    val look = compactLook()
    Box(modifier = Modifier.matchParentSize().onGloballyPositioned { if (!growth.moving) growth.cover = it.boundsInRoot() }.graphicsLayer { alpha = if (growth.moving) 0f else 1f }, propagateMinConstraints = true) { TravelingCover(growth.pictures, look) }
    if (growth.involves(player = false)) Box(modifier = with(growth) { Modifier.matchParentSize().cover(player = false) }) { if (growth.moving) TravelingPlayerCover(growth) }
}

@Composable
private fun compactLook(): CoverLook {
    val corner = CasaTheme.shapes.inBar
    return remember(corner) { CoverLook(corner = { corner.topStart.toPx(it, this) }) }
}

/* The one cover, drawn alike by either end of its way. */
@Composable
internal fun TravelingPlayerCover(growth: PlayerGrowth) {
    val from = compactLook()
    TravelingCover(growth.pictures, from, growth.landing?.look ?: from, far = growth::open)
}

/* The compact player's words make way for the cover that grows beside them, instead of going under it. */
internal fun GraphicsLayerScope.makesWay(growth: PlayerGrowth) {
    if (!growth.moving) return
    val landing = growth.landing?.place ?: return
    translationX = pushedBy(growth.cover, growth.compact ?: return, landing, growth.window, growth.open)
}

/* Where the cover is on its way. A record can stand partly outside of the window: its label goes there only at the end, and
   the cover keeps inside the container until then, as far from its edge as in the bar. */
internal fun coverAt(cover: Rect, landing: Rect, bar: Rect, open: Float): Rect {
    val straight = lerp(cover, landing, COVER_KEEPS_IN)
    val inside = lerp(bar.left, 0f, COVER_KEEPS_IN) + (cover.left - bar.left)
    val bend = straight.translate((inside - straight.left).coerceAtLeast(0f), 0f)
    return if (open <= COVER_KEEPS_IN) lerp(cover, bend, open / COVER_KEEPS_IN) else lerp(bend, landing, (open - COVER_KEEPS_IN) / (1f - COVER_KEEPS_IN))
}

private const val COVER_KEEPS_IN = 0.6f

/* In the bar's own pixels, which grow with it to the width of the `window`. */
internal fun pushedBy(cover: Rect, bar: Rect, landing: Rect, window: Float, open: Float): Float {
    val grown = lerp(bar.width, window, open) / bar.width
    val right = coverAt(cover, landing, bar, open).right - lerp(bar.left, 0f, open)
    return (right / grown - (cover.right - bar.left)).coerceAtLeast(0f)
}

/* On the destinations under the compact player: the container's lower edge goes down to the window's as it grows, and they go
   ahead of it, so that it never lies over them. `below` is what is between them and the window's edge. */
@Composable
internal fun Modifier.makesWayForPlayer(below: Dp): Modifier {
    val growth = LocalPlayerGrowth.current ?: return this
    return graphicsLayer {
        if (!growth.moving) return@graphicsLayer
        translationY = (size.height + below.toPx()) * growth.open
        alpha = 1f - (growth.open / CasaMotion.BAR_GONE_BY).coerceIn(0f, 1f)
    }
}

internal fun Modifier.at(place: Rect) = layout { measurable, _ ->
    val cover = measurable.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
    layout(cover.width, cover.height) { cover.place(place.left.roundToInt(), place.top.roundToInt()) }
}
