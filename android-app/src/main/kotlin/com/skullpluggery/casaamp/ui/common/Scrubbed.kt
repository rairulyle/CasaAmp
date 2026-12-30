package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.createChildTransition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow

/* The shared elements of a change that a finger can hold anywhere. The platform's transition is sought to where that is, and
   not played: what gives it its pace, a finger or a spring, is outside. So all in it is linear, and as long. */
internal const val SCRUBBED_MILLIS = 1000

internal fun <T> linear(): FiniteAnimationSpec<T> = tween(SCRUBBED_MILLIS, easing = LinearEasing)

val scrubbedBounds = BoundsTransform { _, _ -> linear() }

@Stable
class Scrubbed internal constructor(private val transition: Transition<Boolean>, far: State<Float>) {
    /* From 0 to 1, in step with the shared elements. */
    val far: Float by far

    /* Neither here nor there. */
    val moving: Boolean get() = transition.currentState != transition.targetState

    val toThere: Boolean get() = transition.targetState

    /* Whether that side is one of the two the change is between, or the one it rests at. A shared element of the other would
       keep the match, and with it the places both had when it was found, wherever they are by the next time. */
    fun involves(there: Boolean): Boolean = transition.currentState == there || transition.targetState == there

    /* Where a shared element is when the change is there, or when it is not. */
    @Composable
    fun side(there: Boolean): AnimatedVisibilityScope {
        val side = transition.createChildTransition(label = "scrubbedSide") {
            if (it == there) EnterExitState.Visible else if (there) EnterExitState.PreEnter else EnterExitState.PostExit
        }
        return remember(side) {
            object : AnimatedVisibilityScope {
                override val transition = side
            }
        }
    }
}

/* `setsOut` says whether it is about to leave the end it is at: the other one is composed and matched then, before anything moves.
   What joins later goes the whole way in the time that is left, behind all the rest. */
@Composable
fun rememberScrubbed(setsOut: () -> Boolean, progress: () -> Float): Scrubbed {
    val now by rememberUpdatedState(progress)
    val sets by rememberUpdatedState(setsOut)
    val state = remember { SeekableTransitionState(progress() >= 1f) }
    val transition = rememberTransition(state, label = "scrubbed")
    val far = transition.animateFloat(transitionSpec = { linear() }, label = "far") { if (it) 1f else 0f }
    LaunchedEffect(state) { snapshotFlow { now().coerceIn(0f, 1f) to sets() }.collect { (progress, leaves) -> state.follow(progress, leaves) } }
    return remember(transition, far) { Scrubbed(transition, far) }
}

/* It goes on from the end it was last at, so that turning round on the way is no new change. */
internal suspend fun SeekableTransitionState<Boolean>.follow(progress: Float, setsOut: Boolean) = when {
    progress <= 0f && setsOut && !currentState -> seekTo(0f, targetState = true)
    progress <= 0f -> if (currentState || targetState) snapTo(false) else Unit
    progress >= 1f && setsOut && currentState -> seekTo(0f, targetState = false)
    progress >= 1f -> if (!currentState || !targetState) snapTo(true) else Unit
    currentState -> seekTo(1f - progress, targetState = false)
    else -> seekTo(progress, targetState = true)
}
