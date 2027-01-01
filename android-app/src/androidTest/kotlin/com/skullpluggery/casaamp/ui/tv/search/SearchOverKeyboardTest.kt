package com.skullpluggery.casaamp.ui.tv.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.library.SourceChoice
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.ui.common.Edges
import com.skullpluggery.casaamp.ui.common.VoiceInput
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.openKeyboard
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.BarAtTop
import com.skullpluggery.casaamp.ui.tv.frame.BarFacts
import com.skullpluggery.casaamp.ui.tv.frame.BrowseFrame
import com.skullpluggery.casaamp.ui.tv.frame.FrameState
import com.skullpluggery.casaamp.ui.tv.frame.LocalFrame
import com.skullpluggery.casaamp.ui.tv.frame.TopBar
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.tv.frame.speakerFace
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WINDOW = "window"
private val sideways = WindowLayout(914.dp, 411.dp, television = false, insets = Edges(top = 32.dp))
private val keyboard = 261.dp

class SearchOverKeyboardTest {
    @get:Rule val rule = screenRule()

    private val frame = FrameState()

    private fun typeIn(layout: WindowLayout, motion: Boolean = true) {
        rule.show(layout, motion) {
            Box(Modifier.fillMaxSize().wrapContentSize(Alignment.TopStart, unbounded = true).size(layout.width, layout.height).testTag(WINDOW)) {
                CompositionLocalProvider(LocalFrame provides frame) {
                    BrowseFrame(Destination.Search, Destination.Search, onGoHome = {}, onTop = { true }) {
                        SearchScreen(
                            query = TextFieldState(),
                            results = null,
                            shown = null,
                            recent = emptyList(),
                            source = SourceChoice(),
                            baseUrl = "",
                            voice = VoiceInput(available = true),
                            request = null,
                            onRequestTaken = {},
                            onItem = {},
                            onSearchFor = {},
                            onSource = {},
                            onClearRecent = {},
                            onSearchNow = {},
                            onRetry = {},
                        )
                    }
                    BarAtTop(frame) {
                        TopBar(
                            BarFacts(Destination.Search, previewNowPlaying, position = { 0.0 }, playerShown = true, silentHere = false, offersStats = false, onPress = {}, onPrevious = {}),
                            speaker = speakerFace(notice = null, speaker = null, noSpeaker = null),
                            account = null,
                            frame = frame,
                        )
                    }
                }
            }
        }
        rule.settle()
        rule.onNode(hasSetTextAction()).requestFocus()
        rule.settle()
    }

    private fun keyboardTakes(height: Dp) {
        rule.openKeyboard(height)
        rule.settle()
    }

    private val barShown get() = rule.onAllNodes(hasContentDescription("Library")).fetchSemanticsNodes().isNotEmpty()

    private fun theFieldShowsWhole(layout: WindowLayout) {
        val window = rule.onNodeWithTag(WINDOW).fetchSemanticsNode().positionInRoot.y
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode()
        val top = field.positionInRoot.y - window
        val ring = with(rule.density) { CasaSpace.focusRingWidth.toPx() }
        with(rule.density) {
            val bottom = top + field.size.height + ring
            assertTrue(top - ring >= layout.edges.top.toPx(), "the field starts at ${top.toDp()}")
            assertTrue(bottom <= (layout.height - keyboard).toPx(), "the field ends at ${bottom.toDp()}, the keyboard starts at ${layout.height - keyboard}")
        }
    }

    private fun overAKeyboardInALowWindow(motion: Boolean) {
        typeIn(sideways, motion)
        val barHeight = frame.barHeight
        keyboardTakes(keyboard)
        theFieldShowsWhole(sideways)
        assertEquals(false, barShown)
        keyboardTakes(0.dp)
        assertEquals(true to barHeight, barShown to frame.barHeight)
    }

    @Test fun inALowWindowTheBarGivesWayToTheFieldWhileTheKeyboardIsOpen() = overAKeyboardInALowWindow(motion = true)

    @Test fun soItDoesWithReducedEffects() = overAKeyboardInALowWindow(motion = false)

    @Test fun whereBothFitTheBarStays() {
        val tall = sideways.copy(height = 500.dp)
        typeIn(tall)
        keyboardTakes(keyboard)
        theFieldShowsWhole(tall)
        assertEquals(true, barShown)
    }

    @Test fun aKeyboardThatTakesNoRoomLeavesTheBar() {
        typeIn(sideways)
        keyboardTakes(0.dp)
        assertEquals(true, barShown)
    }
}
