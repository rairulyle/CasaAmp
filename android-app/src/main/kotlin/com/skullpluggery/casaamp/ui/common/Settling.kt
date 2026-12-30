package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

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

/* On its own to `place`, as fast as a finger was. Whatever moved it stops, and a finger that comes stops this. `ready` is what
   has to be done before it sets out, and `spec` null puts it there at once. It never goes past the outermost places. */
internal suspend fun <T> AnchoredDraggableState<T>.settleAt(place: T, spec: AnimationSpec<Float>?, speed: Float = 0f, ready: suspend () -> Unit = {}) =
    anchoredDrag(place) { places, to ->
        ready()
        if (spec != null) animate(requireOffset(), places.positionOf(to), speed, spec) { at, pace -> dragTo(at.coerceIn(places.minPosition(), places.maxPosition()), pace) }
    }

/* A finger has it: whatever moved it stops, at once, so that no pull is lost. Not with a finger's own priority: this may not be
   over yet when a quick finger lets go, and would then keep it from settling. */
internal fun AnchoredDraggableState<*>.held(scope: CoroutineScope) {
    scope.launch(start = CoroutineStart.UNDISPATCHED) { anchoredDrag {} }
}
