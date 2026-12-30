package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import kotlinx.coroutines.delay

/* On a button's glyph: it goes in while the button is pressed. */
@Composable
internal fun Modifier.givesWay(interactions: InteractionSource): Modifier {
    val pressed by interactions.collectIsPressedAsState()
    if (!LocalEffects.current.motion) return this
    val scale = animateFloatAsState(if (pressed) CasaMotion.PRESSED_GLYPH else 1f, CasaMotion.glyphGivesWay, label = "pressedGlyph")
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
        delay(order * CasaMotion.MORE_STEP_MILLIS)
        come.animateTo(1f, CasaMotion.moreComes)
    }
    return come.asState()
}
