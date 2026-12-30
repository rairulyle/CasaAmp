/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerPageTransition.kt (the springs, when a released drag opens or
 * closes, the card's outline growing into the screen, the rows that rise as it does and the line that flies between the
 * card and its page) and app/src/main/kotlin/com/mochyy/mochymusic/ui/player/PlayerBottomCardStack.kt (the card's
 * corner, fill and outline), licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026: one page
 * instead of two that switch, the palette's color instead of white, places kept relative to the screen, no motion with
 * "reduce effects", and a page that is open again after the window changes.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val FLING_DECIDES = 1.4f
private const val PROJECTED_SECONDS = 0.14f
private const val OPENS_FROM = 0.38f
private const val MAX_CARRIED_SPEED = 4.5f
/* The player is gone before the page comes, but for the line that flies: their words would be seen over each other, under a
   finger that holds them there. */
private const val PLAYER_GONE_BY = 0.3f
private const val PAGE_COMES_FROM = 0.3f
private const val PAGE_COMES_OVER = 0.45f
private const val DIM_PEAK = 0.22f
private const val CARD_FILL = 0.025f
private const val CARD_OUTLINE = 0.08f
private val outlineWidth = 1.15.dp
private val cardBleed = 100.dp
private val rowRise = 120.dp
private val rowRiseStep = 26.dp
private const val MAX_RISE_STEPS = 12
internal val lyricsCardCorner = 24.dp

private val openSpring = spring(dampingRatio = 0.92f, stiffness = 230f, visibilityThreshold = 0.0005f)
private val closeSpring = spring(dampingRatio = 0.98f, stiffness = 260f, visibilityThreshold = 0.0005f)

/* Whether the lyrics end up open when a finger lets go of them at `progress`, moving at `speed` a second. Either way it
   has to bring them the same part of the way. */
internal fun opensWhenLetGo(progress: Float, speed: Float, wasOpen: Boolean): Boolean =
    if (abs(speed) > FLING_DECIDES) speed > 0f else progress + speed * PROJECTED_SECONDS > if (wasOpen) 1f - OPENS_FROM else OPENS_FROM

internal fun smoothStep(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/* The outline between the card and the whole screen. */
internal fun growingCard(card: Rect, screen: Size, progress: Float): Rect {
    val t = progress.coerceIn(0f, 1f)
    return Rect(lerp(card.left, 0f, t), lerp(card.top, 0f, t), lerp(card.right, screen.width, t), lerp(card.bottom, screen.height, t))
}

/* The lyrics between the card at the bottom of now playing (`progress` 0) and the whole screen (1). What moves between
   the two notes its place here, in the screen's coordinates. */
@Stable
class LyricsStage internal constructor(private val scope: CoroutineScope, open: Boolean = false) {
    var open by mutableStateOf(open)
        private set
    private val settled = Animatable(if (open) 1f else 0f)
    private var held by mutableStateOf<Float?>(null)
    private var readying by mutableStateOf(false)
    private var job: Job? = null
    internal var motion = true

    val progress: Float get() = held ?: settled.value
    val shown: Boolean by derivedStateOf { this.open || readying || held != null || settled.value > 0f }

    internal val setsOut: Boolean get() = readying || held != null

    /* Closed, they hand the focus to the card they went into, once. */
    internal var focusToCard by mutableStateOf(false)

    /* While a finger holds the card, the player under it must stay for the card to follow the finger; and before the page goes back
       it must be laid out for the cover to know its place in it, which it may never have been. */
    internal val playerGone: Boolean by derivedStateOf { held == null && !readying && settled.value >= PLAYER_GONE_BY }

    internal var screen: LayoutCoordinates? = null
    internal var column by mutableStateOf<Rect?>(null)
    internal var art by mutableStateOf<Pair<NowPlayingLook, Rect>?>(null)
    internal var cover by mutableStateOf<Rect?>(null)
    internal var card by mutableStateOf<Rect?>(null)
    /* How far the turntable's record has turned, for the cover that lands on it or leaves it. */
    internal val turned = mutableFloatStateOf(0f)
    internal var cardLine by mutableStateOf(Offset.Unspecified)
    internal var pageLine by mutableStateOf(Offset.Unspecified)
    internal var cardStands by mutableStateOf(false)
    internal val cardFocus = FocusRequester()

    fun show() = goTo(true)

    fun hide() {
        if (!shown) return
        focusToCard = true
        goTo(false)
    }

    fun take() {
        job?.cancel()
        held = progress.coerceIn(0f, 1f)
    }

    fun move(by: Float) {
        held = held?.let { (it + by).coerceIn(0f, 1f) }
    }

    fun letGo(speed: Float) {
        val at = held ?: return
        goTo(opensWhenLetGo(at, speed, wasOpen = open), speed.coerceIn(-MAX_CARRIED_SPEED, MAX_CARRIED_SPEED))
    }

    private fun goTo(open: Boolean, speed: Float = 0f) {
        this.open = open
        job?.cancel()
        job = scope.launch {
            held?.let { settled.snapTo(it) }
            held = null
            when {
                !motion -> settled.snapTo(if (open) 1f else 0f)
                open -> {
                    if (settled.value == 0f) ready()
                    settled.animateTo(1f, openSpring, speed)
                }
                else -> {
                    if (settled.value == 1f) ready()
                    settled.animateTo(0f, closeSpring, speed)
                }
            }
        }
    }

    /* The other end is composed and drawn unseen first: as part of the first frames of the motion it would make them late. */
    private suspend fun ready() {
        readying = true
        try {
            /* The cover's place in the player is known only once that has been laid out. */
            repeat(if (art == null) 4 else 2) { withFrameNanos { } }
        } finally {
            readying = false
        }
    }
}

@Composable
fun rememberLyricsStage(open: Boolean): LyricsStage {
    val scope = rememberCoroutineScope()
    val stage = rememberSaveable(saver = Saver({ it.open }, { LyricsStage(scope, it) })) { LyricsStage(scope, open) }
    val motion = LocalEffects.current.motion
    SideEffect { stage.motion = motion }
    return stage
}

/* Whether the listener wants the lyrics open or in their card. That holds from track to track: a track without lyrics closes
   them, which is no choice, and the next one with lyrics has them as they were. */
@Stable
internal class LyricsChoice(open: Boolean) {
    var open by mutableStateOf(open)
        private set

    fun moved(open: Boolean, offered: Boolean) {
        if (offered) this.open = open
    }
}

@Composable
internal fun rememberLyricsChoice(startsOpen: Boolean): LyricsChoice =
    rememberSaveable(saver = Saver({ it.open }, { LyricsChoice(it) })) { LyricsChoice(startsOpen) }

val LocalLyricsStage = staticCompositionLocalOf<LyricsStage?> { null }

private fun LyricsStage.placeOf(part: LayoutCoordinates): Rect? = screen?.takeIf { it.isAttached }?.localBoundingBoxOf(part, clipBounds = false)

/* On the player: it fades as the lyrics grow over it, and once they cover it nothing of it is drawn or can be pressed. */
internal fun Modifier.behindLyrics(stage: LyricsStage): Modifier = onPlaced { stage.screen = it }.layout { measurable, constraints ->
    val player = measurable.measure(constraints)
    layout(player.width, player.height) {
        if (!stage.playerGone) player.placeWithLayer(0, 0) { alpha = 1f - smoothStep(stage.progress / PLAYER_GONE_BY) }
    }
}

/* On the player's artwork: a cover travels to it and from it. */
@Composable
internal fun Modifier.lyricsArt(look: NowPlayingLook): Modifier {
    val stage = LocalLyricsStage.current ?: return this
    DisposableEffect(stage, look) { onDispose { if (stage.art?.first == look) stage.art = null } }
    return onPlaced { part -> stage.art = stage.placeOf(part)?.let { look to it } }
}

/* On the column with the player's text and controls: the card stands under it. Without one it stands in the middle. */
@Composable
internal fun Modifier.lyricsColumn(): Modifier {
    val stage = LocalLyricsStage.current ?: return this
    DisposableEffect(stage) { onDispose { stage.column = null } }
    return onPlaced { stage.column = stage.placeOf(it) }
}

/* On the player's lowest controls: with keys, down from them goes to the card. */
@Composable
internal fun Modifier.aboveLyricsCard(): Modifier {
    val stage = LocalLyricsStage.current?.takeIf { it.cardStands } ?: return this
    return focusProperties { down = stage.cardFocus }
}

internal fun Modifier.lyricsPart(stage: LyricsStage, onPlace: (Rect) -> Unit): Modifier = onPlaced { part -> stage.placeOf(part)?.let(onPlace) }

/* The card runs off the screen, so that no line closes it at the bottom. */
internal fun Density.pastTheEdge(card: Rect): Rect = card.copy(bottom = card.bottom + cardBleed.toPx())

internal fun DrawScope.drawLyricsCard(at: Rect, corner: Float, color: Color, fill: Float = 1f, outline: Float = 1f) {
    val radius = CornerRadius(corner)
    if (fill > 0f) drawRoundRect(color.copy(alpha = CARD_FILL * fill), at.topLeft, at.size, radius)
    if (outline > 0f) drawRoundRect(color.copy(alpha = CARD_OUTLINE * outline), at.topLeft, at.size, radius, style = Stroke(outlineWidth.toPx()))
}

/* The glass growing from the card into the screen, thinning out as it does, over a player that dims on the way. */
internal fun Modifier.growingGlass(stage: LyricsStage, color: Color, scrim: Color): Modifier = drawBehind {
    val card = stage.card ?: return@drawBehind
    val t = stage.progress.coerceIn(0f, 1f)
    if (t == 0f || t == 1f) return@drawBehind
    drawRect(scrim.copy(alpha = DIM_PEAK * sin(PI.toFloat() * t)))
    drawLyricsCard(
        at = growingCard(pastTheEdge(card), size, t),
        corner = lerp(lyricsCardCorner.toPx(), 0f, t),
        color = color,
        fill = 1f - smoothStep((t - 0.3f) / 0.65f),
        outline = 1f - smoothStep(t / 0.55f),
    )
}

private class CardShape(var at: Rect, var corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(RoundRect(at, CornerRadius(corner)))
}

/* On the player's column, which the card grows over: the card is of glass, and the words on it would be seen among the controls behind. */
@Composable
internal fun Modifier.outsideGrowingCard(): Modifier {
    val stage = LocalLyricsStage.current ?: return this
    val outline = remember { Path() }
    return drawWithContent {
        val card = stage.card
        val t = stage.progress.coerceIn(0f, 1f)
        val column = stage.column
        val screen = stage.screen?.size?.toSize()
        if (card == null || column == null || screen == null || t == 0f) return@drawWithContent drawContent()
        outline.rewind()
        outline.addRoundRect(RoundRect(growingCard(pastTheEdge(card), screen, t).translate(-column.topLeft), CornerRadius(lerp(lyricsCardCorner.toPx(), 0f, t))))
        clipPath(outline, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }
}

/* On the lyrics' page: it shows only inside the growing card. */
@Composable
internal fun Modifier.insideGrowingCard(stage: LyricsStage): Modifier {
    val outline = remember { CardShape(Rect.Zero, 0f) }
    return graphicsLayer {
        val card = stage.card
        clip = card != null && stage.progress < 1f
        shape = RectangleShape
        if (clip && card != null) {
            outline.at = growingCard(pastTheEdge(card), size, stage.progress)
            outline.corner = lerp(lyricsCardCorner.toPx(), 0f, stage.progress.coerceIn(0f, 1f))
            shape = outline
        }
    }
}

/* On a part of the page: it rises into its place, later the further down it stands. */
internal fun Modifier.risesWithLyrics(stage: LyricsStage, step: () -> Int): Modifier = graphicsLayer { rise(stage.progress, step()) }

/* On the names beside the small cover: that lies over their place until it is nearly as small as it gets. */
internal fun Modifier.comesWithCover(stage: LyricsStage): Modifier = graphicsLayer { alpha = smoothStep((stage.progress - NAMES_COME_FROM) / (1f - NAMES_COME_FROM)) }

private const val NAMES_COME_FROM = 0.8f

internal fun GraphicsLayerScope.rise(progress: Float, step: Int, from: Float = rowRise.toPx()) {
    if (progress == 1f) return
    translationY = (from + rowRiseStep.toPx() * step.coerceIn(0, MAX_RISE_STEPS)) * (1f - progress)
    alpha = smoothStep((progress - PAGE_COMES_FROM) / PAGE_COMES_OVER)
}

/* The card's line and the page's own copy of it travel the same way at the same time, and the first hands over to the
   second. `pivot` is where the words start in what flies. */
internal fun GraphicsLayerScope.flyFromCard(stage: LyricsStage, pivot: Offset, cardToPage: Float): Boolean {
    val from = stage.cardLine
    val to = stage.pageLine
    if (from == Offset.Unspecified || to == Offset.Unspecified) return false
    val e = stage.progress
    fly((from - to) * (1f - e), lerp(cardToPage, 1f, e), pivot)
    alpha = smoothStep((e - 0.06f) / 0.36f)
    return true
}

/* The lines under the one that flies keep under it. */
internal fun GraphicsLayerScope.followFromCard(stage: LyricsStage, step: Int) {
    val flight = stage.cardLine.y - stage.pageLine.y
    if (step > 0 && !flight.isNaN()) rise(stage.progress, step, from = flight) else rise(stage.progress, 0)
}

internal fun GraphicsLayerScope.flyToPage(stage: LyricsStage, pivot: Offset, cardToPage: Float) {
    val from = stage.cardLine
    val to = stage.pageLine
    val e = stage.progress
    if (e == 0f) return
    alpha = 1f - smoothStep(e / 0.38f)
    if (from != Offset.Unspecified && to != Offset.Unspecified) fly((to - from) * e, lerp(1f, 1f / cardToPage, e), pivot)
}

private fun GraphicsLayerScope.fly(by: Offset, scale: Float, pivot: Offset) {
    if (size.width <= 0f || size.height <= 0f) return
    transformOrigin = TransformOrigin(pivot.x / size.width, pivot.y / size.height)
    scaleX = scale
    scaleY = scale
    translationX = by.x
    translationY = by.y
}
