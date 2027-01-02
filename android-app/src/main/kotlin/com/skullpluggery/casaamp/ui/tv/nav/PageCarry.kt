package com.skullpluggery.casaamp.ui.tv.nav

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.util.lerp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.theme.backdropWhile
import com.skullpluggery.casaamp.ui.tv.frame.pageDim
import kotlin.math.exp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/* How small the page has got: 0 as large as the window, 1 as small as it gets. */
internal fun carriedShrink(far: Float, short: Float): Float = if (short <= 0f) 0f else 1f - exp(-far / (short * CasaMotion.CARRIED_REACH))

/* A page on the finger that swipes back: it stays under the fingertip and shrinks as it is carried. */
@Stable
internal class PageCarry {
    var held by mutableStateOf(false)
        private set
    var moved by mutableStateOf(Offset.Zero)
        private set
    var anchor = Offset.Zero
        private set
    private var grip = Offset.Zero

    /* Back in its place, and still over the page behind until that is gone. */
    var home by mutableStateOf(false)
        private set

    /* A finger that catches the page on its way home takes it from where it is. */
    fun take(at: Offset) {
        if (!held || home) {
            anchor = at
            moved = Offset.Zero
        }
        home = false
        grip = at - moved
        held = true
    }

    fun follow(finger: Offset) {
        moved = finger - grip
    }

    suspend fun goHome() {
        val from = moved
        animate(1f, 0f, animationSpec = CasaMotion.pageGoesHome) { left, _ -> moved = from * left }
        home = true
    }

    fun land() {
        held = false
        home = false
    }
}

/* Between the system's back gesture and the pages. A page whose cover flies back to its card is left to the pages' host, which
   plays the flight under the finger. With any other the host only puts the page behind in place while a finger carries the one in
   front: it would else play its transition under the finger, and have what is left of it to show once the finger lets go, which
   after a long swipe is nothing. */
internal class PageBack(val system: NavigationEventDispatcherOwner, private val scope: CoroutineScope, private val motion: () -> Boolean) : NavigationEventDispatcherOwner {
    override val navigationEventDispatcher = NavigationEventDispatcher()

    var front: PageCarry? = null
    var carried by mutableStateOf<PageCarry?>(null)
        private set
    private var goingHome: Job? = null
    private var begun = false

    /* Whether the page that leaves, or left last, went back under a finger. */
    var byFinger = false
        private set

    private val fromSystem = FromSystem()
    private val toPages = ToPages()

    fun attach() {
        system.navigationEventDispatcher.addHandler(fromSystem)
        navigationEventDispatcher.addInput(toPages)
    }

    fun detach() {
        navigationEventDispatcher.removeInput(toPages)
        fromSystem.remove()
    }

    fun landed(page: PageCarry) {
        page.land()
        if (carried === page) carried = null
    }

    fun gone(page: PageCarry) {
        if (front === page) front = null
        if (carried === page) carried = null
    }

    private val NavigationEvent.finger: Offset?
        get() = Offset(touchX, touchY).takeIf { swipeEdge != NavigationEvent.EDGE_NONE && touchX.isFinite() && touchY.isFinite() }

    private inner class FromSystem : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = false) {
        override fun onBackStarted(event: NavigationEvent) {
            val finger = event.finger
            val caught = goingHome?.isActive == true
            goingHome?.cancel()
            val page = front.takeIf { finger != null && motion() }
            carried = page
            begun = true
            byFinger = finger != null
            if (page == null || finger == null) return toPages.start(event)
            page.take(finger)
            if (!caught) toPages.start(NavigationEvent(swipeEdge = event.swipeEdge))
        }

        override fun onBackProgressed(event: NavigationEvent) {
            val page = carried ?: return toPages.progress(event)
            event.finger?.let(page::follow)
        }

        override fun onBackCompleted() {
            goingHome?.cancel()
            if (!begun) byFinger = false
            begun = false
            toPages.complete()
        }

        override fun onBackCancelled() {
            begun = false
            val page = carried ?: return toPages.cancel()
            goingHome = scope.launch {
                page.goHome()
                toPages.cancel()
            }
        }
    }

    private inner class ToPages : NavigationEventInput() {
        fun start(event: NavigationEvent) = dispatchOnBackStarted(event)
        fun progress(event: NavigationEvent) = dispatchOnBackProgressed(event)
        fun complete() = dispatchOnBackCompleted()
        fun cancel() = dispatchOnBackCancelled()

        /* With no page to go back to, back is the system's own. */
        override fun onHasEnabledHandlersChanged(hasEnabledHandlers: Boolean) {
            fromSystem.isBackEnabled = hasEnabledHandlers
        }
    }
}

/* `pages` is the host. What a page itself does with back goes to the system's line, see `CarriedPage`. */
@Composable
internal fun PagesBack(pages: @Composable (PageBack?) -> Unit) {
    val system = LocalNavigationEventDispatcherOwner.current ?: return pages(null)
    val scope = rememberCoroutineScope()
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    val back = remember(system) { PageBack(system, scope) { motion } }
    DisposableEffect(back) {
        back.attach()
        onDispose { back.detach() }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back) { pages(back) }
}

/* Whatever closes something on a page comes before the page itself, as its handlers are added after the host's. A page that `flies`
   is not carried. */
@Composable
internal fun CarriedPage(back: PageBack?, inFront: Boolean, flies: Boolean = false, page: @Composable (Modifier) -> Unit) {
    if (back == null) return page(Modifier)
    val carry = remember { PageCarry() }
    DisposableEffect(back, carry, inFront, flies) {
        if (inFront && !flies) back.front = carry
        onDispose { if (back.front === carry) back.front = null }
    }
    DisposableEffect(back, carry) { onDispose { back.gone(carry) } }
    val shown = LocalNavAnimatedContentScope.current.transition
    LaunchedEffect(back, carry, shown) {
        snapshotFlow { carry.home && shown.targetState == EnterExitState.Visible && shown.currentState == EnterExitState.Visible }
            .filter { it }
            .collect { back.landed(carry) }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides back.system) { page(Modifier.carried(carry)) }
}

@Composable
private fun Modifier.carried(carry: PageCarry): Modifier = this
    .drawBehind { if (carry.held) drawRect(Color.Black, alpha = pageDim(carriedShrink(carry.moved.getDistance(), size.minDimension))) }
    .graphicsLayer {
        if (!carry.held) return@graphicsLayer
        val shrink = carriedShrink(carry.moved.getDistance(), size.minDimension)
        val scale = lerp(1f, CasaMotion.CARRIED_SMALLEST, shrink)
        transformOrigin = TransformOrigin(0f, 0f)
        translationX = carry.anchor.x * (1f - scale) + carry.moved.x
        translationY = carry.anchor.y * (1f - scale) + carry.moved.y
        scaleX = scale
        scaleY = scale
        shape = RoundedCornerShape(CasaMotion.carriedCorner * (shrink / CORNER_BY).coerceAtMost(1f) / scale)
        clip = true
    }
    .backdropWhile { carry.held }

/* How far shrunk the page has its whole corner. */
private const val CORNER_BY = 0.1f
