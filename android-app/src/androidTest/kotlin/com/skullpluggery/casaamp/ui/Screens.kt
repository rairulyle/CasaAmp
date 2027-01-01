package com.skullpluggery.casaamp.ui

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.tooling.PreviewActivity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaThemePreview
import com.skullpluggery.casaamp.theme.Effects
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme

typealias ScreenRule = AndroidComposeTestRule<ActivityScenarioRule<PreviewActivity>, PreviewActivity>

val television = WindowLayout(960.dp, 540.dp, television = true)
val phone = WindowLayout(411.dp, 891.dp, television = false)

/* As large as the emulator's own window, for what is measured by it. */
val window: WindowLayout
    get() = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.run { WindowLayout((widthPixels / density).dp, (heightPixels / density).dp, television = true) }

fun screenRule(): ScreenRule = createAndroidComposeRule<PreviewActivity>()

/* Shows what a test is about and holds the clock, so that the test says which frame it looks at. */
fun ScreenRule.show(layout: WindowLayout = television, motion: Boolean = true, content: @Composable () -> Unit) {
    InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    setContent {
        CasaThemePreview(Themes.dynamic) {
            CompositionLocalProvider(LocalWindowLayout provides layout, LocalEffects provides Effects(motion)) {
                CasaAmpTheme { Column(Modifier.fillMaxSize().background(CasaTheme.colors.background).padding(CasaSpace.edgeHorizontal)) { content() } }
            }
        }
    }
    waitForIdle()
    mainClock.autoAdvance = false
}

/* A sheet's window is in front of the activity's, and a pill's takes no keys. */
private fun inFront(): View =
    WindowInspector.getGlobalWindowViews().last { (it.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0 }

fun ScreenRule.press(vararg keys: Int) = runOnUiThread {
    keys.forEach { key -> listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { inFront().dispatchKeyEvent(KeyEvent(it, key)) } }
}

/* A key that is held repeats. */
fun ScreenRule.hold(key: Int) = runOnUiThread {
    listOf(0, 1).forEach { inFront().dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, it)) }
    inFront().dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
}

fun ScreenRule.goBack() = runOnUiThread { checkNotNull(inFront().findViewTreeOnBackPressedDispatcherOwner()).onBackPressedDispatcher.onBackPressed() }

/* Tells the window in front that a keyboard is there, which some of a television's are without any height. */
fun ScreenRule.openKeyboard(height: Dp) {
    val ime = WindowInsetsCompat.Type.ime()
    val insets = WindowInsetsCompat.Builder().setInsets(ime, Insets.of(0, 0, 0, with(density) { height.roundToPx() })).setVisible(ime, true).build()
    runOnUiThread { ViewCompat.dispatchApplyWindowInsets(inFront().findViewById<ViewGroup>(android.R.id.content).getChildAt(0), insets) }
}

fun ScreenRule.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

fun ScreenRule.settle() = mainClock.advanceTimeBy(2_000)
