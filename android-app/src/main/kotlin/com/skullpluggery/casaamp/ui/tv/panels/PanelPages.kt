package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.tv.nav.PageChange
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.pageChange
import com.skullpluggery.casaamp.ui.tv.nav.transform
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/* Whether the panel itself is still on its way in: its page is then just there, as at the party a panel opens with. */
internal val LocalPanelComes = compositionLocalOf { false }

/* The pages of a panel: the `first`, or one opened from there, `front` being the one in use. They change as the app's own do,
   and a finger that swipes back holds the change anywhere. The parts of a page share the one transition, so they move as one.
   A page that is not in front takes no focus, and one that comes back to the front asks for it anew. */
internal class PanelPages<P>(private val first: P, private val front: P, private val change: SeekableTransitionState<P>, private val transition: Transition<P>) {
    @Composable
    fun Part(modifier: Modifier = Modifier, page: @Composable (page: P, inFront: Boolean) -> Unit) {
        val motion = LocalEffects.current.motion
        val comes = LocalPanelComes.current
        val width = with(LocalDensity.current) { LocalWindowLayout.current.panelWidth.toPx() }.roundToInt()
        transition.AnimatedContent(
            modifier = modifier,
            transitionSpec = {
                if (comes) atOnce else pageChange(motion, byFinger = false).transform(if (targetState == first) PageWay.Back else PageWay.Forward, width) using
                    SizeTransform(clip = false) { _, _ -> if (motion) CasaMotion.rowMakesRoom else snap() }
            },
        ) { shown -> PanelPage(inFront = front == shown) { page(shown, front == shown) } }
    }

    /* They stand beside one that stays, and so change in their place. */
    @Composable
    fun Buttons(buttons: @Composable (page: P) -> Unit) {
        val motion = LocalEffects.current.motion
        val comes = LocalPanelComes.current
        transition.AnimatedContent(
            transitionSpec = {
                val fades = if (comes) atOnce else if (motion) fadeIn(CasaMotion.pageFades) togetherWith fadeOut(CasaMotion.pageFades) else PageChange.Fade.transform(PageWay.Forward)
                fades using null
            },
            contentAlignment = Alignment.CenterEnd,
        ) { shown -> PanelPage(inFront = front == shown) { buttons(shown) } }
    }

    /* Goes before the pages in the panel's content: it comes after the panel's own Back then, and before one of theirs. */
    @Composable
    fun Back(onBack: () -> Unit) {
        val scope = rememberCoroutineScope()
        val motion by rememberUpdatedState(LocalEffects.current.motion)
        PredictiveBackHandler(enabled = front != first) { swipe ->
            try {
                swipe.collect { if (motion) change.seekTo(it.progress, first) }
                onBack()
            } catch (e: CancellationException) {
                scope.launch { change.animateTo(front) }
                throw e
            }
        }
    }
}

@Composable
internal fun <P> rememberPanelPages(first: P, front: P): PanelPages<P> {
    val change = remember { SeekableTransitionState(front) }
    val transition = rememberTransition(change, label = "panelPages")
    LaunchedEffect(front) { change.animateTo(front) }
    return PanelPages(first, front, change, transition)
}

/* What stands in for a list in a panel, and the list itself: loading, nothing there, failed. Each fades into the other. */
@Composable
internal fun <S> ColumnScope.PanelState(state: S, content: @Composable ColumnScope.(state: S, inFront: Boolean) -> Unit) {
    AnimatedContent(
        targetState = state,
        modifier = Modifier.weight(1f, fill = false),
        transitionSpec = { PageChange.Fade.transform(PageWay.Forward) using null },
        label = "panelState",
    ) { shown ->
        val inFront = shown == state
        CompositionLocalProvider(LocalLeaves provides (!inFront || LocalLeaves.current)) { Column(Modifier.focusGroup()) { content(shown, inFront) } }
    }
}

private val atOnce = EnterTransition.None togetherWith ExitTransition.None

@Composable
private fun PanelPage(inFront: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLeaves provides !inFront) { Box(Modifier.focusGroup()) { content() } }
}
