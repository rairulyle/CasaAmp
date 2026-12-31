package com.skullpluggery.casaamp.ui.tv.panels

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRowChoice
import com.skullpluggery.casaamp.ui.common.HomeRowsUi
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.television
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val HELD = "Up or Down, then OK"

class HomeRowsPanelMovesTest {
    @get:Rule val rule = screenRule()

    private fun choice(name: String, shown: Boolean = true) = HomeRowChoice(HomeRow(name, "recommendations", name, null), shown)

    private var rows by mutableStateOf(listOf(choice("One"), choice("Two"), choice("Three"), choice("Four", shown = false)))
    private var open by mutableStateOf(true)
    private val orders = mutableListOf<List<String>>()

    private fun reorder(ids: List<String>) {
        orders += ids.map { id -> rows.first { it.row.id == id }.row.name }
        rows = ids.map { id -> rows.first { it.row.id == id } } + rows.filter { it.row.id !in ids }
    }

    private fun showEditor(layout: WindowLayout = television) {
        val actions = HomeRowsActions({}, { id, shown -> rows = rows.map { if (it.row.id == id) it.copy(shown = shown) else it } }, ::reorder, { _, _ -> }, {})
        rule.show(layout) { HomeRowsPanel(open, HomeRowsUi(Loadable.Ready(rows)), message = null, actions, onClose = { open = false }) }
        rule.settle()
    }

    private fun row(name: String) = rule.onNode(hasText(name) and hasClickAction())

    private fun pressAndSettle(vararg keys: Int) = keys.forEach {
        rule.press(it)
        rule.settle()
    }

    private fun goBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.settle()
    }

    @Test fun okPicksARowUpTheKeysMoveItAndOkPutsItDown() {
        showEditor()
        row("One").assertIsFocused()
        pressAndSettle(KEYCODE_DPAD_CENTER)
        rule.onNodeWithText(HELD).assertExists()
        pressAndSettle(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_UP)
        assertEquals(emptyList(), orders, "nothing changes before it is put down")
        pressAndSettle(KEYCODE_DPAD_CENTER)
        assertEquals(listOf(listOf("Two", "One", "Three")), orders)
        rule.onNodeWithText(HELD).assertDoesNotExist()
        row("One").assertIsFocused()
        pressAndSettle(KEYCODE_DPAD_DOWN)
        row("Three").assertIsFocused()
    }

    @Test fun backPutsAPickedUpRowBackAndOnlyThenClosesTheEditor() {
        showEditor()
        pressAndSettle(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN)
        goBack()
        assertEquals(emptyList(), orders)
        assertTrue(open, "Back closed the editor")
        row("One").assertIsFocused()
        assertEquals(listOf("One", "Two", "Three"), listOf("One", "Two", "Three").sortedBy(::top))
        goBack()
        assertEquals(false, open)
    }

    @Test fun aRowComesToHomeWithOneOk() {
        showEditor()
        pressAndSettle(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
        assertTrue(rows.all { it.shown })
    }

    @Test fun renamingARowFarDownComesBackToIt() {
        rows = List(12) { choice("Row $it") }
        showEditor()
        repeat(10) { pressAndSettle(KEYCODE_DPAD_DOWN) }
        pressAndSettle(KEYCODE_DPAD_RIGHT)
        rule.onNodeWithText("Rename").performClick()
        rule.settle()
        rule.onNodeWithText("Leave it empty to use “Row 10”.").assertExists()
        goBack()
        row("Row 10").assertIsFocused()
    }

    private fun top(name: String) = row(name).fetchSemanticsNode().boundsInRoot.top

    private fun dragOneOnePlaceDown(rest: Long, from: TouchInjectionScope.() -> Offset) {
        showEditor(phone)
        rule.onNodeWithText("Four").performClick()
        rule.settle()
        val height = top("Two") - top("One")
        row("One").performTouchInput { down(from()) }
        rule.mainClock.advanceTimeBy(rest)
        repeat(12) {
            row("One").performTouchInput { moveBy(Offset(0f, height / 10f)) }
            rule.frames(2)
        }
        assertEquals(emptyList(), orders)
        row("One").performTouchInput { up() }
        rule.settle()
        assertEquals(listOf(listOf("Two", "One", "Three", "Four")), orders)
    }

    private val handle: TouchInjectionScope.() -> Offset = { Offset(32.dp.toPx(), centerY) }

    @Test fun aHeldFingerDragsARow() = dragOneOnePlaceDown(rest = 700) { center }

    @Test fun theHandleDragsARowAtOnce() = dragOneOnePlaceDown(rest = 0, handle)

    @Test fun theHandleDragsARowAfterAFingerRestedOnItToo() = dragOneOnePlaceDown(rest = 700, handle)
}
