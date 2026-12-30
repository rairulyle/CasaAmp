/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/studio/PlayerSelector.kt (studioSheetLayer, which turns the player
 * into a card, and the cards beside it with their corner, gap and hairline) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/studio/StudioHaptics.kt (holdAnywhere, the hold on what nothing
 * else takes), licensed under the GNU General Public License, version 3. Changed for CasaAmp, 2026: the cards hold CasaAmp's
 * own now playing, one pill names the look and chooses it, and a line of text tells of the hold once.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.overscroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.withoutVisualEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.playback.NowPlaying
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.Effects
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.CasaPill
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PressWatch
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.byTouch
import com.skullpluggery.casaamp.ui.common.clickOrHold
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.LocalPlayerGrowth
import com.skullpluggery.casaamp.ui.tv.settings.words
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull

private val cardCorner = 34.dp
private val cardGap = 18.dp
private val shortBelow = 480.dp
private const val DIMMED_AROUND_CARDS = 0.5f

internal val hintAfter = 1.seconds
internal val hintFor = 5.seconds

internal class LookCard(val look: NowPlayingLook, @StringRes val title: Int)

internal val lookCards = NowPlayingLook.entries.map { LookCard(it, it.words.name) }

/* How the picker asks for the player: as itself, or `still` as the preview on a card. `picking` while cards can be chosen.
   `onHold` opens the picker; null where it cannot. */
class PlayerShown(val look: NowPlayingLook, val still: Boolean, val picking: Boolean, val onHold: (() -> Unit)?)

/* What a player shows of the music. A preview shows the same as the live player: only its motion stops, and a message is said
   once. */
class PlayerFacts(val state: NowPlaying?, val position: () -> Double, val message: PlaybackMessage?)

internal fun PlayerFacts.on(shown: PlayerShown) = if (shown.still) PlayerFacts(state, position, message = null) else this

/* On a preview a line of lyrics that is too long stands instead of sliding by. */
internal val LocalStillPlayer = staticCompositionLocalOf { false }

/* Around now playing: holding the player turns it into a card among the other looks' cards, and the one chosen grows back
   into the player. The live player keeps its place in the composition throughout. */
@Composable
fun LookPicker(
    look: NowPlayingLook,
    hasTrack: Boolean,
    panelOpen: Boolean,
    hintDue: Boolean,
    onHinted: () -> Unit,
    onChoose: (NowPlayingLook) -> Unit,
    onLeave: () -> Unit,
    player: @Composable (PlayerShown) -> Unit,
) {
    val layout = LocalWindowLayout.current
    val scope = rememberCoroutineScope()
    val cards = rememberPagerState { lookCards.size }
    val picker = remember {
        LookPickerState(scope) { card, spec -> if (spec == null) cards.requestScrollToPage(card) else cards.animateScrollToPage(card, animationSpec = spec) }
    }
    /* Pulled past the first or the last, the cards give as any list does. The pager that is pulled is over them, and empty. */
    val pastTheEnds = rememberOverscrollEffect()
    val motion = LocalEffects.current.motion
    SideEffect { picker.motion = motion }
    val haptics = LocalHapticFeedback.current
    val live = lookCards.indexOfFirst { it.look == look }
    val liveNow by rememberUpdatedState(live)
    val hinted by rememberUpdatedState(onHinted)
    val leave by rememberUpdatedState(onLeave)
    val layers = remember(picker) { PlayerLayers { leave() } }
    layers.Holds(PlayerLayer.Picker, isOpen = { picker.isOpen }, close = { picker.close(liveNow) })
    BackHandler { layers.close() }
    val offered = picksLooks(hasTrack, panelOpen)
    LaunchedEffect(offered) { if (!offered) picker.close(liveNow) }
    val onHold = remember(picker) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            hinted()
            picker.open(liveNow)
        }
    }
    val choose = { card: Int -> if (card == live) picker.close(live) else picker.choose(card) { onChoose(lookCards[card].look) } }
    KeepsControls(picker.engaged)
    val presses = remember { PressWatch() }
    val colors = CasaTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (!picker.engaged || event.key == Key.Back) return@onPreviewKeyEvent false
            val down = event.type == KeyEventType.KeyDown
            when (pickerKeyOf(event.key)) {
                PickerKey.Left -> if (down) picker.step(by = -1, cards)
                PickerKey.Right -> if (down) picker.step(by = 1, cards)
                /* The rest of the hold that opened the cards chooses none of them. */
                PickerKey.Choose -> if (if (down) presses.down(event.nativeKeyEvent.repeatCount) != null else presses.up() != null) choose(cards.targetPage)
                null -> Unit
            }
            true
        },
    ) {
        if (picker.engaged) {
            Box(modifier = Modifier.fillMaxSize().drawBehind { drawRect(colors.scrim.copy(alpha = 1f), alpha = DIMMED_AROUND_CARDS * picker.shrink.value.coerceIn(0f, 1f)) })
        }
        Box(modifier = if (picker.engaged) Modifier.fillMaxSize().overscroll(pastTheEnds) else Modifier.fillMaxSize()) {
            Box(modifier = if (picker.engaged) Modifier.fillMaxSize().clearAndSetSemantics { }.card(picker, cards, live, layout) { 1f } else Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalPlayerLayers provides layers) {
                    player(PlayerShown(look, still = false, picking = picker.isOpen, onHold = onHold.takeIf { offered }))
                }
            }
            if (picker.engaged) {
                CompositionLocalProvider(LocalEffects provides Effects(motion = false), LocalStillPlayer provides true) {
                    lookCards.forEachIndexed { index, card ->
                        key(card.look) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clearAndSetSemantics { }
                                    .focusProperties { onEnter = { cancelFocusChange() } }
                                    .focusGroup()
                                    .card(picker, cards, index, layout) { if (index == live) picker.cover.value else 1f },
                            ) {
                                player(PlayerShown(card.look, still = true, picking = true, onHold = null))
                            }
                        }
                    }
                }
            }
        }
        if (picker.engaged) Choices(picker, cards, pastTheEnds, layers, live, layout, choose)
        if (offered && !picker.engaged && layers.top == PlayerLayer.Sheet) HoldHint(hintDue, layout, onHinted)
    }
}

/* What takes every touch while the picker is up, and the name of the look in the middle, which also chooses it. */
@Composable
private fun BoxScope.Choices(
    picker: LookPickerState,
    cards: PagerState,
    pastTheEnds: OverscrollEffect?,
    layers: PlayerLayers,
    live: Int,
    layout: WindowLayout,
    choose: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val window = with(density) { Size(layout.width.toPx(), layout.height.toPx()) }
    val resting = remember(window, density) { density.places(shrink = 1f, window, layout) }
    val middle = cards.currentPage
    val card = layout.width * resting.scale
    val named = remember { FocusRequester() }
    KeepsFocus(focused = false, elsewhere = !picker.isOpen, target = named)
    val onTap by rememberUpdatedState { tap: CardTap ->
        when (tap) {
            is CardTap.Choose -> choose(tap.card)
            is CardTap.BringForward -> picker.bringForward(tap.card)
            CardTap.Close -> picker.close(live)
        }
    }
    /* Its pages are as wide and as far apart as the cards, and hold nothing: a card is the whole player, drawn under it. */
    HorizontalPager(
        state = cards,
        contentPadding = PaddingValues(horizontal = (layout.width - card) / 2),
        pageSize = PageSize.Fixed(card),
        pageSpacing = cardGap,
        userScrollEnabled = picker.isOpen,
        overscrollEffect = pastTheEnds?.withoutVisualEffect(),
        flingBehavior = PagerDefaults.flingBehavior(cards, snapAnimationSpec = if (picker.motion) CasaMotion.cardsMove else snap()),
        modifier = Modifier
            .fillMaxSize()
            .pulledClosed(PlayerLayer.Picker, layers)
            .pointerInput(resting) { detectTapGestures { at -> onTap(resting.tapped(at, cards.middle, lookCards.size)) } },
    ) { Spacer(modifier = Modifier.fillMaxSize()) }
    CasaPill(
        text = stringResource(lookCards[middle].title),
        onClick = { choose(middle) },
        icon = AppIcons.Check.takeIf { middle == live },
        modifier = Modifier
            .focusRequester(named)
            .align(Alignment.TopCenter)
            .padding(top = with(density) { resting.bottom.toDp() } + CasaSpace.medium)
            .graphicsLayer { alpha = picker.shrink.value.coerceIn(0f, 1f) },
    )
}

/* Whether to show the hint for the hold: after a while, once in full. A message in its place, which is told by `free`, comes
   before it, and the hint begins anew after that. */
internal suspend fun showHintOnce(free: Flow<Boolean>, due: () -> Boolean, show: (Boolean) -> Unit, onHinted: () -> Unit) = free.distinctUntilChanged().collectLatest { isFree ->
    show(false)
    if (!isFree) return@collectLatest
    delay(hintAfter)
    if (!due()) return@collectLatest
    show(true)
    delay(hintFor)
    show(false)
    onHinted()
}

/* Tells of the hold over the artwork, once on this device, in words for what is used. */
@Composable
private fun BoxScope.HoldHint(due: Boolean, layout: WindowLayout, onHinted: () -> Unit) {
    val dueNow by rememberUpdatedState(due && layout.artShown)
    val hinted by rememberUpdatedState(onHinted)
    var shows by remember { mutableStateOf(false) }
    val touch = byTouch()
    val frame = LocalFrame.current
    val growth = LocalPlayerGrowth.current
    LaunchedEffect(touch, frame, growth) { showHintOnce(snapshotFlow { frame.pills == 0 && growth?.moving != true }, due = { dueNow }, show = { shows = it }, onHinted = { hinted() }) }
    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .align(Alignment.TopStart)
            .fillMaxWidth(if (layout.artAbove) 1f else layout.artMaxWidth / layout.width)
            .padding(top = layout.edges.top + CasaSpace.small, start = CasaSpace.medium, end = CasaSpace.medium),
    ) {
        AnimatedVisibility(visible = shows, enter = fadeIn(), exit = fadeOut()) {
            Text(
                text = stringResource(if (touch) R.string.now_playing_hold_hint else R.string.now_playing_hold_ok_hint),
                style = CasaType.body,
                color = CasaTheme.colors.text,
                textAlign = TextAlign.Center,
                modifier = Modifier.background(CasaTheme.colors.overArt, CasaTheme.shapes.pill).padding(horizontal = CasaSpace.medium, vertical = CasaSpace.small),
            )
        }
    }
}

private fun Density.places(shrink: Float, window: Size, layout: WindowLayout) =
    CardPlaces(shrink, window, gap = cardGap.toPx(), short = layout.height < shortBelow)

/* The card in the middle, with fractions between two. */
private val PagerState.middle: Float get() = currentPage + currentPageOffsetFraction

/* From the card that is there or on its way, so that two quick presses are two cards. */
private fun LookPickerState.step(by: Int, cards: PagerState) = bringForward((cards.targetPage + by).coerceIn(0, lookCards.lastIndex))

/* The whole window drawn as the card at `index`. */
@Composable
private fun Modifier.card(picker: LookPickerState, cards: PagerState, index: Int, layout: WindowLayout, strength: () -> Float): Modifier {
    val colors = CasaTheme.colors
    return graphicsLayer {
        val places = places(picker.shrink.value, size, layout)
        if (!places.shows(index, cards.middle)) {
            alpha = 0f
            return@graphicsLayer
        }
        alpha = strength()
        scaleX = places.scale
        scaleY = places.scale
        translationX = places.across(index, cards.middle)
        translationY = places.down
        shape = RoundedCornerShape(cardCorner.toPx() * picker.shrink.value.coerceIn(0f, 1f) / places.scale)
        clip = true
    }.drawWithContent {
        val shrunk = picker.shrink.value.coerceIn(0f, 1f)
        val scale = places(shrunk, size, layout).scale
        drawRect(colors.background, alpha = shrunk)
        drawContent()
        drawRoundRect(
            color = colors.outline,
            cornerRadius = CornerRadius(cardCorner.toPx() * shrunk / scale),
            alpha = shrunk,
            style = Stroke(CasaSpace.hairline.toPx() * 2 / scale),
        )
    }
}

/* Null where a held OK does what it always does. */
internal val LocalLookHold = compositionLocalOf<(() -> Unit)?> { null }

/* On the player's own controls: with a remote the artwork cannot be held, so OK held on any of them offers the looks. */
@Composable
internal fun Modifier.okOrLooks(onClick: () -> Unit): Modifier {
    val hold = LocalLookHold.current ?: return this
    return clickOrHold(onClick, hold)
}

/* A finger held still where nothing else takes it. Placed inside the screen's own tap, so that what a control takes is
   already marked as taken and the screen's tap is not. The rest of that touch belongs to the hold. */
internal fun Modifier.heldStill(onHold: () -> Unit): Modifier = pointerInput(onHold) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (down.isConsumed) return@awaitEachGesture
        val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent()
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                val moved = (finger.position - down.position).getDistance()
                if (!staysHeld(finger.pressed, finger.isConsumed, event.changes.size, moved, viewConfiguration.touchSlop)) break
            }
        }
        if (ended != null) return@awaitEachGesture
        onHold()
        while (true) {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
            if (event.changes.none { it.pressed }) break
        }
    }
}

/* Takes every finger put down on what it is around. The progress bar needs it: its gestures start in a coroutine of their
   own, which misses the very first touch and leaves it to the hold. */
internal fun Modifier.neverHeld(): Modifier = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
}
