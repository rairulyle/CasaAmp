package com.skullpluggery.casaamp.ui.common

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val PROMPT = "Servers can't be found without local network access."

class LocalNetworkPromptTest {
    @get:Rule val rule = screenRule()

    private var ui by mutableStateOf(ServerPickerState.Ui(searched = true))
    private val address = TextFieldState()
    private val addressFocus = FocusRequester()
    private val focusHeld = mutableListOf<Boolean>()

    private fun showPicker(motion: Boolean = true) = rule.show(motion = motion) {
        Column {
            ServerPicker(address, addressFocus, ui, onRefresh = {}, onPicked = {}, noneFound = "None", modifier = Modifier.onFocusChanged { focusHeld += it.hasFocus }.focusGroup())
            Text("Below")
        }
    }

    private val below: Dp get() = rule.onNodeWithText("Below").getUnclippedBoundsInRoot().top

    private fun change(to: ServerPickerState.Ui): List<Dp> {
        val before = below
        rule.runOnUiThread { ui = to }
        return listOf(before) + (1..40).map {
            rule.frames(1)
            below
        }
    }

    private fun assertGoes(places: List<Dp>) {
        val way = places.last() - places.first()
        assertTrue(way.value != 0f && places.any { (it - places.first()) / way in 0.2f..0.8f }, "What is below was never on its way: ${places.distinct()}")
    }

    @Test fun thePromptTakesItsRoomAndGivesItBack() {
        showPicker()
        assertGoes(change(ServerPickerState.Ui(localNetworkWanted = true)))
        rule.onNodeWithText(PROMPT).assertExists()
        assertGoes(change(ServerPickerState.Ui(scanning = true)))
        rule.onNodeWithText(PROMPT).assertDoesNotExist()
    }

    @Test fun withReducedEffectsItIsThereAtOnce() {
        showPicker(motion = false)
        assertEquals(2, change(ServerPickerState.Ui(localNetworkWanted = true)).distinct().size)
        rule.settle()
        assertEquals(2, change(ServerPickerState.Ui(scanning = true)).distinct().size)
    }

    @Test fun theFieldTakesTheFocusOfAPromptThatGoes() {
        ui = ServerPickerState.Ui(localNetworkWanted = true)
        showPicker()
        rule.onNodeWithText("Allow access").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.settle()
        rule.onNodeWithText("Allow access").assertIsFocused()
        focusHeld.clear()
        change(ServerPickerState.Ui(scanning = true))
        rule.onNode(hasSetTextAction()).assertIsFocused()
        assertTrue(focusHeld.none { !it }, "The focus was lost on the way: $focusHeld")
    }
}
