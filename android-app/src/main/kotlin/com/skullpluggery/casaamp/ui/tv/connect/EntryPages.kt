package com.skullpluggery.casaamp.ui.tv.connect

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import com.skullpluggery.casaamp.core.session.SignInPath
import com.skullpluggery.casaamp.core.session.SignInStep
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.LocalLeaves
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.ui.tv.nav.PageWay
import com.skullpluggery.casaamp.ui.tv.nav.pageChange
import com.skullpluggery.casaamp.ui.tv.nav.transform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The screens before Home: who is listening, and the steps of signing in. */
internal sealed interface EntryPage {
    data object Accounts : EntryPage

    data class SignIn(val step: SignInStep) : EntryPage
}

/* What Back goes to from the page in front, or null where it leaves the app. */
internal fun pageBehind(signingIn: Boolean, path: SignInPath, hasAccounts: Boolean): EntryPage? = when {
    !signingIn -> null
    else -> path.back()?.let { EntryPage.SignIn(it.step) } ?: EntryPage.Accounts.takeIf { hasAccounts }
}

internal fun entryWay(from: EntryPage, to: EntryPage, path: SignInPath): PageWay {
    fun depthOf(page: EntryPage) = if (page is EntryPage.SignIn) path.depthOf(page.step) else -1
    return if (depthOf(to) < depthOf(from)) PageWay.Back else PageWay.Forward
}

private class EntryShared(val pages: SharedTransitionScope, val page: AnimatedVisibilityScope)

private val LocalEntryShared = staticCompositionLocalOf<EntryShared?> { null }

/* For what a page has in common with the next one: it stays, and goes to its new place, while the rest changes. */
@Composable
internal fun Modifier.staysAs(name: String): Modifier {
    val shared = LocalEntryShared.current ?: return this
    val motion = LocalEffects.current.motion
    return with(shared.pages) {
        sharedElement(rememberSharedContentState(name), shared.page, boundsTransform = BoundsTransform { _, _ -> if (motion) CasaMotion.rowBoundsMove else snap() })
    }
}

/* Again each time the page comes to the front: under a finger that swipes back it is there before it may have the focus. */
@Composable
internal fun PageFocusEffect(request: () -> Unit) {
    if (!LocalLeaves.current) InitialFocusEffect(request)
}

/* The first of these that is on screen and can have the focus gets it. */
internal fun List<FocusRequester>.focusFirst(): Boolean = any { it.tryRequestFocus() }

/* What a page shows stays as it was while the page leaves: a code that is closed, or an error taken back, would else still change
   on its way out. */
@Composable
internal fun <T> heldOnLeaving(value: T): T {
    val held = remember { arrayOf<Any?>(value) }
    if (!LocalLeaves.current) held[0] = value
    @Suppress("UNCHECKED_CAST")
    return held[0] as T
}

/** `front` with the page under it, which a finger that swipes back brings in as far as it goes. */
@Composable
internal fun EntryPages(front: EntryPage, behind: EntryPage?, way: (from: EntryPage, to: EntryPage) -> PageWay, onBack: () -> Unit, content: @Composable (EntryPage) -> Unit) {
    val change = remember { SeekableTransitionState(front) }
    val transition = rememberTransition(change, label = "entryPages")
    val scope = rememberCoroutineScope()
    val motion by rememberUpdatedState(LocalEffects.current.motion)
    /* The change begins a frame after `front` does, and a page that leaves must know at once. */
    val now by rememberUpdatedState(front)
    LaunchedEffect(front) { change.animateTo(front) }
    PredictiveBackHandler(enabled = behind != null) { swipe ->
        try {
            swipe.collect { if (motion && behind != null) change.seekTo(it.progress, behind) }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { change.animateTo(front) }
            throw e
        }
    }
    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        transition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { pageChange(motion, byFinger = false).transform(way(initialState, targetState)) using null },
        ) { shown ->
            CompositionLocalProvider(LocalLeaves provides (shown != now), LocalEntryShared provides EntryShared(this@SharedTransitionLayout, this)) {
                Box(Modifier.fillMaxSize().focusGroup()) { content(shown) }
            }
        }
    }
}
