package com.skullpluggery.casaamp.ui.tv.frame

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import com.skullpluggery.casaamp.ui.window
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

private const val FRAMES_ON_THE_WAY = 16
private const val PULL = 120f

class BarTouchTest {
    @get:Rule val rule = screenRule()

    private val pressed = mutableListOf<BarItem>()
    private var open by mutableStateOf(false)
    private lateinit var sheet: PlayerSheet

    private fun shows(startsOpen: Boolean) {
        open = startsOpen
        rule.show(WindowLayout(window.width, window.height, television = false)) {
            val scope = rememberCoroutineScope()
            val frame = remember { FrameState() }
            sheet = remember { PlayerSheet(open, scope) }
            frame.playerSheet = sheet
            LaunchedEffect(open) { sheet.settle(open, motion = true) }
            PlayerGrows(sheet, previewNowPlaying) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        BottomBar(BarFacts(Destination.Home, previewNowPlaying, position = { 0.0 }, playerShown = true, silentHere = false, offersStats = true, onPress = { pressed += it }, onPrevious = {}), frame)
                    }
                    PlayerSheetHost(sheet, panelOpen = { false }) { Box(modifier = Modifier.fillMaxSize().pulledDown { true }) }
                }
            }
        }
        rule.settle()
    }

    private fun pullAt(place: Offset, by: Float) = rule.onRoot().performTouchInput {
        down(place)
        repeat(4) { moveBy(Offset(0f, by / 4)) }
        up()
    }

    private fun assertBarAnswers() {
        val search = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.nav_search)
        rule.onNodeWithContentDescription(search).performTouchInput { click() }
        rule.settle()
        assertEquals(listOf(BarItem.Search), pressed)
    }

    private fun assertOnItsWay() = assertTrue(sheet.offset in 0.01f..0.99f, "${sheet.offset}")

    @Test
    fun theBarAnswersAfterAFingerCaughtThePlayerOnItsWayDown() {
        shows(startsOpen = true)
        open = false
        rule.frames(FRAMES_ON_THE_WAY)
        assertOnItsWay()
        pullAt(rule.onNodeWithTag(MINI_PLAYER_TAG).fetchSemanticsNode().boundsInRoot.center, PULL)
        rule.settle()
        assertBarAnswers()
        assertTrue(sheet.gone, "left at ${sheet.offset}")
    }

    @Test
    fun theBarAnswersWhileThePlayerIsClosed() {
        shows(startsOpen = false)
        assertBarAnswers()
    }

    @Test
    fun aFingerStillOnTheCompactPlayerDoesNotKeepThePlayerFromOpening() {
        shows(startsOpen = false)
        val player = rule.onNodeWithTag(MINI_PLAYER_TAG).fetchSemanticsNode().boundsInRoot.center
        rule.onRoot().performTouchInput { down(player) }
        open = true
        rule.frames(FRAMES_ON_THE_WAY)
        assertOnItsWay()
        rule.onRoot().performTouchInput {
            repeat(4) { moveBy(Offset(0f, -PULL / 4)) }
            up()
        }
        rule.settle()
        assertTrue(sheet.covers, "left at ${sheet.offset}")
    }
}
