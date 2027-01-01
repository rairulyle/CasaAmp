package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.diagnostics.TouchRecord
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule
import org.junit.Test

private const val WINDOW = "window"

class TouchRecordingTest {
    @get:Rule val rule = screenRule()

    private val scope = MainScope()
    private val lines = mutableListOf<String>()
    private val record = TouchRecord(scope, lines::add)
    private var pressed = 0

    @After fun end() = scope.cancel()

    private fun shows() {
        rule.show {
            CompositionLocalProvider(LocalTouchRecord provides record) {
                Box(Modifier.fillMaxSize().testTag(WINDOW).recordsTouches { "the page" }) { Box(Modifier.size(60.dp).clickable { pressed++ }) }
            }
        }
    }

    private fun touch(place: Offset) {
        rule.onNodeWithTag(WINDOW).performTouchInput { click(place) }
        rule.settle()
    }

    @Test
    fun itTellsWhatWasTakenAndTakesNothingItself() {
        shows()
        rule.runOnUiThread { record.set(true) }
        rule.settle()
        touch(Offset(20f, 20f))
        rule.onNodeWithTag(WINDOW).performTouchInput { click(center) }
        rule.onNodeWithTag(WINDOW).performTouchInput { swipe(center, center + Offset(0f, 200f)) }
        rule.settle()
        assertEquals(1, pressed)
        assertEquals(listOf("taken", "nothing took it", "nothing took it"), lines.drop(1).map { it.substringAfterLast(", ") })
        assertTrue(lines[1].startsWith("tap at ") && lines[3].startsWith("drag from "), "$lines")
    }

    @Test
    fun nothingIsNotedWhileItIsOff() {
        shows()
        touch(Offset(20f, 20f))
        assertEquals(1, pressed)
        assertEquals(emptyList(), lines)
    }
}
