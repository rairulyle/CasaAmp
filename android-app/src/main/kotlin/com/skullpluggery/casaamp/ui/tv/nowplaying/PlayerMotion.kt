/*
 * Contains values adapted from Mochy Music (https://github.com/realidkroo/Mochy-Music), commit
 * 079c5e5d62fab52bf21e2bcc5acfa12a40e1fb75, files under app/src/main/kotlin/com/mochyy/mochymusic/ui/player:
 * TurntableControls.kt (how far a button's glyph goes in under a press, and its spring) and
 * PlayerExpandMenuOverlay.kt (the springs, the size at the start and the steps of the list behind the chevron), licensed
 * under the GNU General Public License, version 3. Changed for CasaAmp, 2026: the values alone, on its own parts.
 */
package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlinx.coroutines.delay

private const val PRESSED_GLYPH = 0.84f
private val pressSpring = spring<Float>(dampingRatio = 0.77f, stiffness = 720f)

internal const val MORE_START_SCALE = 0.7f
private const val MORE_STEP_MILLIS = 40L
private val moreSpring = spring<Float>(dampingRatio = 0.76f, stiffness = 260f)
internal val moreLeaves: FiniteAnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 380f)

/* On a button's glyph: it goes in while the button is pressed. */
@Composable
internal fun Modifier.givesWay(interactions: InteractionSource): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    if (!LocalEffects.current.motion) return this
    val scale = animateFloatAsState(if (pressed) PRESSED_GLYPH else 1f, pressSpring, label = "pressedGlyph")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/* From 0 to 1, and a little past it, for the row `order` steps from what opened the list. */
@Composable
internal fun moreRowCome(order: Int): State<Float> {
    val motion = LocalEffects.current.motion
    val come = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(come) {
        delay(order * MORE_STEP_MILLIS)
        come.animateTo(1f, moreSpring)
    }
    return come.asState()
}
