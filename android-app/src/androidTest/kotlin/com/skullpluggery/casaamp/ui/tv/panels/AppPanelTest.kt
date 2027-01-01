package com.skullpluggery.casaamp.ui.tv.panels

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.goBack
import com.skullpluggery.casaamp.ui.openKeyboard
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.window
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule

private const val HANDLE = "Drag handle"

class AppPanelTest {
    @get:Rule val rule = screenRule()

    private var first by mutableStateOf(false)
    private var second by mutableStateOf(false)
    private val opener = FocusRequester()

    private val byTouch get() = window.copy(television = false)

    private fun showPanels(layout: WindowLayout, rows: Int = 3) {
        rule.show(layout) {
            Box(Modifier.testTag("opener").focusRequester(opener).focusable().height(40.dp).fillMaxWidth())
            LaunchedEffect(first) { if (!first) opener.requestFocus() }
            AppPanel(first, "First", onClose = { first = false }) { Rows("first", rows) }
            AppPanel(second, "Second", onClose = { second = false }) { Rows("second", 2) }
        }
        rule.settle()
    }

    @Composable
    private fun Rows(name: String, count: Int) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            repeat(count) { Box(Modifier.testTag("$name $it").then(if (it == 0) Modifier.focusRequester(focus) else Modifier).focusable().fillMaxWidth().height(64.dp)) }
        }
    }

    private fun open() {
        first = true
        settle()
    }

    /* A window that comes is laid out before its clock goes on. */
    private fun settle() = repeat(3) {
        rule.waitForIdle()
        rule.settle()
    }

    private fun back() {
        rule.goBack()
        settle()
    }

    private fun keys(vararg keys: Int) = keys.forEach {
        rule.press(it)
        rule.settle()
    }

    private fun handleTop() = rule.onNodeWithContentDescription(HANDLE).fetchSemanticsNode().boundsInWindow.top

    @Test fun aSheetIsAsTallAsWhatIsInItAndStandsOnTheWindowsBottom() {
        showPanels(byTouch, rows = 1)
        open()
        val height = rule.activity.window.decorView.height
        val row = rule.onNodeWithTag("first 0").assertIsDisplayed().fetchSemanticsNode().boundsInWindow
        assertTrue(row.top > height / 2 && row.bottom <= height, "$row of $height")
        rule.onNodeWithContentDescription(HANDLE).assertIsDisplayed()
    }

    @Test fun aFingerPullsTheSheetDown() {
        showPanels(byTouch)
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        open()
        rule.onNodeWithContentDescription(HANDLE).performTouchInput { swipe(center, center.copy(y = center.y + 900.dp.toPx()), durationMillis = 200) }
        rule.settle()
        assertEquals(false, first)
        rule.onNodeWithContentDescription(HANDLE).assertDoesNotExist()
    }

    private val bars get() = checkNotNull(ViewCompat.getRootWindowInsets(rule.activity.window.decorView)).getInsets(WindowInsetsCompat.Type.systemBars())

    /* A sheet halfway up, with a row that leaves `free` pixels of the window above the sheet once `opens` is called. Less than
       `near` pixels from there the sheet grows by what is missing. */
    private fun showOpeningRow(free: Int, near: Int = 0) {
        var more by mutableStateOf(0.dp)
        rule.show(byTouch) {
            AppPanel(first, "First", onClose = { first = false }) {
                if (near > 0) Box(Modifier.heightIn(max = with(rule.density) { near.toDp() }).windowInsetsPadding(WindowInsets(top = free + near)))
                Column(Modifier.testTag("list").verticalScroll(rememberScrollState())) {
                    Box(Modifier.testTag("button").fillMaxWidth().height(64.dp).clickable { presses++ })
                    Box(Modifier.fillMaxWidth().height(window.height / 2))
                    Box(Modifier.fillMaxWidth().height(more))
                }
            }
        }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        open()
        val list = rule.onNodeWithTag("list").fetchSemanticsNode()
        val height = list.positionInWindow.y + list.size.height + bars.bottom - rule.activity.window.decorView.height / 2
        opens = { more = with(rule.density) { (rule.activity.window.decorView.height - free - height).toDp() } }
    }

    private var presses = 0
    private var opens = {}

    private fun pullUp(steps: Int = 20, midway: () -> Unit = {}) {
        val handle = rule.onNodeWithContentDescription(HANDLE)
        val step = Offset(0f, -rule.activity.window.decorView.height / 40f)
        handle.performTouchInput { down(center) }
        repeat(steps) {
            if (it == steps / 2) midway()
            handle.performTouchInput { moveBy(step) }
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        handle.performTouchInput { up() }
        settle()
    }

    private fun assertTakesATouch() {
        val before = presses
        rule.onNodeWithTag("button").performTouchInput { click() }
        rule.settle()
        assertEquals(before + 1, presses)
    }

    @Test fun aSheetThatReachesUnderTheStatusBarTakesATouchAfterAFingerPulledItUp() {
        showOpeningRow(free = bars.top / 2)
        opens()
        settle()
        assertTakesATouch()
        val half = handleTop()
        pullUp()
        assertTrue(handleTop() < half / 2, "$half to ${handleTop()}")
        assertTakesATouch()
    }

    /* The release then ends beside the place that the sheet has by now. */
    @Test fun aSheetThatGrowsInTheLastFrameOfItsReleaseTakesATouch() {
        showOpeningRow(free = bars.top * 2, near = 3)
        opens()
        settle()
        pullUp(steps = 14)
        assertTakesATouch()
    }

    @Test fun aFingerThatRestsKeepsTheSheetItHasPulled() {
        showOpeningRow(free = bars.top * 2)
        val handle = rule.onNodeWithContentDescription(HANDLE)
        handle.performTouchInput { down(center) }
        repeat(8) {
            if (it == 4) opens()
            handle.performTouchInput { moveBy(Offset(0f, -40.dp.toPx())) }
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()
        }
        val held = handleTop()
        settle()
        assertEquals(held, handleTop())
        handle.performTouchInput { up() }
        settle()
        assertTakesATouch()
    }

    @Test fun aSheetThatGrowsUnderAFingerTakesATouchAfterwards() {
        showOpeningRow(free = bars.top * 2)
        pullUp(midway = opens)
        assertTakesATouch()
    }

    @Test fun aTouchBesideTheSheetClosesIt() {
        showPanels(byTouch)
        open()
        rule.onNodeWithContentDescription("Close sheet").performTouchInput { click(topCenter.copy(y = 80f)) }
        rule.settle()
        assertEquals(false, first)
    }

    @Test fun backClosesASheetAndTheFocusGoesBackToWhatOpenedIt() {
        showPanels(byTouch)
        rule.onNodeWithTag("opener").assertIsFocused()
        open()
        rule.onNodeWithTag("first 0").assertIsFocused()
        back()
        assertEquals(false, first)
        rule.onNodeWithTag("opener").assertIsFocused()
    }

    @Test fun aSheetOpenedAgainOnItsWayDownComesBackUp() {
        showPanels(byTouch)
        open()
        first = false
        rule.mainClock.advanceTimeBy(100)
        open()
        rule.onNodeWithTag("first 0").assertIsDisplayed()
    }

    @Test fun aRemoteStaysInTheSheetAndSeesEveryRowItGoesTo() {
        showPanels(window, rows = 14)
        open()
        val bottom = rule.activity.window.decorView.height
        val handle = handleTop()
        (1..13).forEach { row ->
            keys(KEYCODE_DPAD_DOWN)
            val node = rule.onNodeWithTag("first $row").assertIsFocused().fetchSemanticsNode()
            assertEquals(node.size.height.toFloat(), node.boundsInWindow.height, 1f, "row $row is cut")
            assertTrue(node.boundsInWindow.bottom <= bottom, "row $row at ${node.boundsInWindow}")
            assertEquals(handle, handleTop(), "the sheet went with row $row")
        }
        keys(KEYCODE_DPAD_DOWN)
        rule.onNodeWithTag("first 13").assertIsFocused()
        repeat(15) { keys(KEYCODE_DPAD_UP) }
        rule.onNodeWithTag("first 0").assertIsFocused()
        assertEquals(handle, handleTop())
        back()
        assertEquals(false, first)
        rule.onNodeWithTag("opener").assertIsFocused()
    }

    @Test fun aSecondSheetStacksOverTheFirstAndBackTakesOnlyThatAway() {
        showPanels(byTouch)
        open()
        keys(KEYCODE_DPAD_DOWN)
        second = true
        settle()
        rule.onNodeWithTag("second 0").assertIsFocused()
        rule.onNodeWithTag("first 0").assertExists()
        back()
        assertEquals(true to false, first to second)
        rule.onNodeWithTag("first 1").assertIsFocused()
        back()
        assertEquals(false, first)
    }

    private fun aFieldStandsOver(keyboard: Dp) {
        rule.show(window) { NewPlaylistPanel(visible = first, track = MediaItem(itemId = "1", name = "Track"), message = null, onCreate = { _, _, _, _ -> }, onClose = {}) }
        open()
        rule.openKeyboard(keyboard)
        settle()
        val field = rule.onNode(isFocused()).assert(hasSetTextAction()).fetchSemanticsNode()
        val floor = with(rule.density) { (window.height - maxOf(keyboard, window.height * 0.45f)).toPx() }
        assertTrue(field.boundsInRoot.height >= field.size.height - 1 && field.boundsInRoot.bottom <= floor, "${field.boundsInRoot} of ${field.size} over $floor")
    }

    @Test fun aFieldStandsOverATelevisionKeyboardThatTellsNothing() = aFieldStandsOver(0.dp)

    @Test fun aFieldStandsOverATelevisionKeyboardThatTellsItsSize() = aFieldStandsOver(300.dp)
}
