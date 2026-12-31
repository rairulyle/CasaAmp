package com.skullpluggery.casaamp.ui.tv.settings

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClientCertificateRowTest {
    @get:Rule val rule = screenRule()

    private var certificate by mutableStateOf<String?>(null)
    private var asked = 0

    private fun showRow(motion: Boolean = true) {
        val row = FocusRequester()
        rule.show(motion = motion) {
            SettingRowGroup {
                ClientCertificateRow(certificate, wanted = true, onChoose = { asked++ }, onRemove = { certificate = null }, Modifier.focusRequester(row))
                SettingRow(AppIcons.Server, "Below", onClick = {})
            }
        }
        rule.runOnUiThread { row.requestFocus() }
        rule.settle()
    }

    private val below: Dp get() = rule.onNodeWithText("Below").getUnclippedBoundsInRoot().top

    private fun change(to: String?): List<Dp> {
        val before = below
        rule.runOnUiThread { certificate = to }
        return listOf(before) + (1..40).map {
            rule.frames(1)
            below
        }
    }

    private fun assertGoes(places: List<Dp>) {
        val way = places.last() - places.first()
        assertTrue(way.value != 0f && places.any { (it - places.first()) / way in 0.2f..0.8f }, "The row below was never on its way: ${places.distinct()}")
        assertTrue(places.zipWithNext().all { (from, to) -> kotlin.math.abs((to - from) / way) < 0.5f }, "The row below jumped: ${places.distinct()}")
    }

    @Test fun theCertificateComesAndGoesInPlaceAndTheRowKeepsTheFocus() {
        showRow()
        assertGoes(change("listener"))
        rule.onNodeWithText("Client certificate").assertIsFocused()
        assertGoes(change(null))
        rule.onNodeWithText("Client certificate").assertIsFocused()
        rule.onNodeWithText("listener").assertDoesNotExist()
    }

    @Test fun withReducedEffectsItIsThereAtOnce() {
        showRow(motion = false)
        assertEquals(2, change("listener").distinct().size)
    }

    @Test fun removingItFromTheListGoesBackToTheRowThatAsksForOne() {
        certificate = "listener"
        showRow()
        rule.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN)
        rule.settle()
        rule.onNodeWithText("Remove certificate").assertIsFocused()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
        rule.onNodeWithText("Client certificate").assertIsFocused()
        rule.onNodeWithText("Remove certificate").assertDoesNotExist()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
        assertEquals(1, asked)
        rule.onNodeWithText("Choose another").assertDoesNotExist()
    }
}
