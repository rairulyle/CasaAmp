package com.skullpluggery.casaamp.ui.common

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.AnchoredDraggableState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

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
