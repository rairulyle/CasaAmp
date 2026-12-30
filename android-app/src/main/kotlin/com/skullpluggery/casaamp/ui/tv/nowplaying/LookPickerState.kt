/*
 * Contains code adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 7fdce1d79c68f3be92aa0673cb66480d93a27218, files
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/studio/PlayerStudioState.kt (the order of the steps: cards built
 * before the player shrinks, the chosen look built behind its card before it grows; the spring, the frame counts and the
 * cards' size and place) and
 * app/src/main/kotlin/com/mochyy/mochymusic/ui/player/studio/PlayerSelector.kt (CardGeometry, the resistance past the
 * ends, the flick, and a card at the side coming to the middle before it can be chosen), licensed under the GNU General
 * Public License, version 3. Changed for CasaAmp, 2026: one row of looks, no editor, lock screen or variants; a tap outside
 * closes; without motion every step is at once.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/* A card's size and the height of its middle, as fractions of the window. A short window leaves less, for the name under
   the card. */
private const val CARD_SCALE = 0.72f
private const val CARD_MIDDLE = 0.465f
private const val CARD_SCALE_SHORT = 0.54f
private const val CARD_MIDDLE_SHORT = 0.485f

private const val FRAMES_TO_BUILD_CARDS = 2
private const val FRAMES_TO_BUILD_CHOICE = 3
private const val COVER_FADE_MILLIS = 280
private const val PAST_THE_END = 0.3f
private const val FLICK_REACH = 0.3f
private const val FASTEST_FLICK = 3f
private val moves = spring<Float>(dampingRatio = 0.88f, stiffness = 210f)

/* Where the cards stand while the player has shrunk by `shrink`: 0 is the whole window, 1 a card. `page` is the card in
   the middle, with fractions between two. */
internal class CardPlaces(shrink: Float, private val window: Size, gap: Float, short: Boolean) {
    val scale = 1 + ((if (short) CARD_SCALE_SHORT else CARD_SCALE) - 1) * shrink
    val stride = window.width * scale + gap
    val down = ((if (short) CARD_MIDDLE_SHORT else CARD_MIDDLE) - 0.5f) * window.height * shrink
    val bottom = window.height * (1 + scale) / 2 + down

    fun across(card: Int, page: Float): Float = (card - page) * stride

    fun shows(card: Int, page: Float): Boolean = abs(across(card, page)) < window.width * (1 + scale) / 2

    fun tapped(at: Offset, page: Float, cards: Int): CardTap {
        val fromMiddle = at.x - window.width / 2
        val card = (page + fromMiddle / stride).roundToInt()
        val onCard = card in 0 until cards &&
            abs(fromMiddle - across(card, page)) <= window.width * scale / 2 &&
            abs(at.y - window.height / 2 - down) <= window.height * scale / 2
        return when {
            !onCard -> CardTap.Close
            card == page.roundToInt() -> CardTap.Choose(card)
            else -> CardTap.BringForward(card)
        }
    }
}

internal sealed interface CardTap {
    data class Choose(val card: Int) : CardTap

    data class BringForward(val card: Int) : CardTap

    data object Close : CardTap
}

/* `flick` is in cards a second. */
internal fun restingPage(page: Float, flick: Float, last: Int): Int =
    (page + flick.coerceIn(-FASTEST_FLICK, FASTEST_FLICK) * FLICK_REACH).roundToInt().coerceIn(0, last)

/* `shrink` turns the player into a card. `cover` is how much of the chosen look's card still hides the player, which
   builds that look behind it before it grows. */
@Stable
internal class LookPickerState(private val scope: CoroutineScope) {
    val shrink = Animatable(0f)
    val cover = Animatable(0f)
    var motion = true

    /* Written at once by a drag: an animation's own snap waits its turn, and drags that come faster than frames are lost. */
    var page by mutableFloatStateOf(0f)
        private set
    private var glide by mutableStateOf<Job?>(null)
    val gliding: Boolean get() = glide != null

    /* Whether cards can be chosen; `engaged` lasts until the player has grown back. */
    var isOpen by mutableStateOf(false)
        private set
    var engaged by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun open(live: Int) {
        if (engaged) return
        engaged = true
        isOpen = true
        page = live.toFloat()
        job = scope.launch {
            repeat(FRAMES_TO_BUILD_CARDS) { withFrameNanos { } }
            shrink.move(1f)
        }
    }

    fun close(live: Int) = growBack(live) {}

    fun choose(card: Int, apply: () -> Unit) = growBack(card) {
        cover.snapTo(1f)
        apply()
        repeat(FRAMES_TO_BUILD_CHOICE) { withFrameNanos { } }
    }

    private fun growBack(card: Int, prepare: suspend () -> Unit) {
        if (!isOpen) return
        isOpen = false
        job?.cancel()
        glideTo(card)
        job = scope.launch {
            prepare()
            coroutineScope {
                launch { shrink.move(0f) }
                launch { cover.move(0f, tween(COVER_FADE_MILLIS, easing = LinearOutSlowInEasing)) }
            }
            glide?.join()
            engaged = false
        }
    }

    fun drag(byCards: Float, last: Int) {
        if (!isOpen) return
        stopGliding()
        val pastTheEnd = page < 0f || page > last
        page -= byCards * if (pastTheEnd) PAST_THE_END else 1f
    }

    fun letGo(flick: Float, last: Int) {
        if (isOpen) glideTo(restingPage(page, flick, last), flick)
    }

    fun bringForward(card: Int) {
        if (isOpen) glideTo(card)
    }

    /* The card in the middle, or the one on its way there. */
    fun nearest(last: Int): Int = page.roundToInt().coerceIn(0, last)

    fun step(by: Int, last: Int) = bringForward((nearest(last) + by).coerceIn(0, last))

    private fun glideTo(card: Int, speed: Float = 0f) {
        stopGliding()
        if (!motion) {
            page = card.toFloat()
            return
        }
        glide = scope.launch {
            animate(page, card.toFloat(), speed, moves) { at, _ -> page = at }
            glide = null
        }
    }

    private fun stopGliding() {
        glide?.cancel()
        glide = null
    }

    private suspend fun Animatable<Float, AnimationVector1D>.move(to: Float, spec: AnimationSpec<Float> = moves) {
        if (motion) animateTo(to, spec) else snapTo(to)
    }
}

/* Whether a finger that came down on nothing pressable is still only being held. */
internal fun staysHeld(pressed: Boolean, taken: Boolean, fingers: Int, moved: Float, slop: Float): Boolean =
    pressed && !taken && fingers == 1 && moved <= slop

internal fun picksLooks(hasTrack: Boolean, panelOpen: Boolean): Boolean = hasTrack && !panelOpen

internal enum class PickerKey { Left, Right, Choose }

/* What a key does while the cards are up. Back closes them, and every other key does nothing. */
internal fun pickerKeyOf(key: Key): PickerKey? = when (key) {
    Key.DirectionLeft -> PickerKey.Left
    Key.DirectionRight -> PickerKey.Right
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> PickerKey.Choose
    else -> null
}
