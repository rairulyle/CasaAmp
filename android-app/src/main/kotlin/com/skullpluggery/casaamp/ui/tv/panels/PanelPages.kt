package com.skullpluggery.casaamp.ui.tv.panels

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Transition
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
import androidx.compose.runtime.compositionLocalOf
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

/* Whether the panel itself is still on its way in: its page is then just there, as at the party a panel opens with. */
internal val LocalPanelComes = compositionLocalOf { false }

/* One part of a panel with pages, which change as the app's own do: back to the `first`, or forward from there. All parts share
   the one transition, so they move as one page. `inFront` is false for a page on its way out: it takes no focus, and one that
   turns back halfway asks for it anew. */
@Composable
internal fun <P> Transition<P>.PanelPages(first: P, modifier: Modifier = Modifier, page: @Composable (page: P, inFront: Boolean) -> Unit) {
    val motion = LocalEffects.current.motion
    val comes = LocalPanelComes.current
    val width = with(LocalDensity.current) { LocalWindowLayout.current.panelWidth.toPx() }.roundToInt()
    AnimatedContent(
        modifier = modifier,
        transitionSpec = {
            if (comes) atOnce else pageChange(motion, byFinger = false).transform(if (targetState == first) PageWay.Back else PageWay.Forward, width) using
                SizeTransform(clip = false) { _, _ -> if (motion) CasaMotion.rowMakesRoom else snap() }
        },
    ) { shown -> PanelPage(inFront = targetState == shown) { page(shown, targetState == shown) } }
}

/* The buttons of the pages stand beside one that stays, and so change in their place. */
@Composable
internal fun <P> Transition<P>.PanelPageButtons(buttons: @Composable (page: P) -> Unit) {
    val motion = LocalEffects.current.motion
    val comes = LocalPanelComes.current
    AnimatedContent(
        transitionSpec = {
            val change = if (comes) atOnce else if (motion) fadeIn(CasaMotion.pageFades) togetherWith fadeOut(CasaMotion.pageFades) else PageChange.Fade.transform(PageWay.Forward)
            change using null
        },
        contentAlignment = Alignment.CenterEnd,
    ) { shown -> PanelPage(inFront = targetState == shown) { buttons(shown) } }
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
