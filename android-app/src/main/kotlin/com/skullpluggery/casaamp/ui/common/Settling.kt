package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope

/* What a finger lets go of goes on to the place that `rest` names for where it is and how fast it goes. The platform's own
   choice has one speed for everything, and it is too low for a panel: a finger that lifts slowly would close it. */
internal class Settling<T>(
    private val state: AnchoredDraggableState<T>,
    private val spec: AnimationSpec<Float>,
    private val rest: (offset: Float, speed: Float) -> T,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val to = state.anchors.positionOf(rest(state.requireOffset(), initialVelocity))
        animate(state.requireOffset(), to, initialVelocity, spec) { at, _ -> scrollBy(at - state.requireOffset()) }
        return 0f
    }
}
