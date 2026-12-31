package com.skullpluggery.casaamp.ui.tv.panels

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.playback.SpeakerRow
import com.skullpluggery.casaamp.core.playback.SpeakerStatus
import com.skullpluggery.casaamp.core.playback.StopReach
import com.skullpluggery.casaamp.core.players.SettingsOffer
import com.skullpluggery.casaamp.core.playback.QueueList
import com.skullpluggery.casaamp.debug.FloorActivity
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.core.theme.Themes
import com.skullpluggery.casaamp.ui.common.LocalWindowLayout
import com.skullpluggery.casaamp.ui.common.theme.CasaAmpTheme
import com.skullpluggery.casaamp.ui.phone
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule

private const val FRAMES = 60
private const val LARGEST_STEP = 0.2f

class PanelMotionTest {
    @get:Rule
    val rule = createAndroidComposeRule<FloorActivity>()

    private fun speaker(id: String) =
        SpeakerRow(Player(playerId = id, name = id), selected = false, followerCount = 0, canReceiveQueue = false, status = SpeakerStatus.Idle, isOwn = false)

    private fun show(reduced: Boolean, panel: @Composable () -> Unit) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.activityRule.scenario.onActivity {
            it.setContent { CasaTheme(spec = Themes.dynamic, artUrl = null, reduceEffects = reduced) { CompositionLocalProvider(LocalWindowLayout provides phone) { CasaAmpTheme(panel) } } }
        }
    }

    private var first by mutableStateOf(speaker("First"))

    private fun showSpeakers(reduced: Boolean = false) {
        val actions = SpeakerActions({}, { _, _ -> }, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, { _, _ -> true }, { _, _ -> }, { _, _ -> }, { _, _ -> }, { _, _ -> }, {})
        show(reduced) {
            SpeakersPanel(
                visible = true, loaded = true, speakers = listOf(speaker("Above"), first, speaker("Second")), thisTv = null, group = null, settingsOffer = SettingsOffer(all = true),
                openSettings = null, partyOffered = false, party = null, message = null, actions = actions, onClose = {},
            )
        }
        rule.onAllNodesWithContentDescription("More")[1].performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun showQueue(reduced: Boolean = false) {
        val actions = QueueActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {}, {})
        val items = List(3) { QueueItem(queueItemId = "item-$it", queueId = "first", name = "Track $it") }
        show(reduced) {
            QueuePanel(
                visible = true, queue = QueueList(queueId = "first", items = items, total = items.size, currentItemId = "item-0"), partyOn = false, endlessMix = false,
                playingFrom = null, baseUrl = "https://music.example.com", message = null, actions = actions, onClose = {},
            )
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun <T> eachFrame(read: () -> T): List<T> = List(FRAMES) {
        rule.mainClock.advanceTimeByFrame()
        read()
    }

    private fun assertNeverJumps(places: List<Float>) {
        val way = abs(places.last() - places.first())
        assertTrue(places.zipWithNext().all { (from, to) -> abs(to - from) <= way * LARGEST_STEP + 1f }, "jumps: $places")
    }

    private fun assertGlides(places: List<Float>) {
        assertTrue(abs(places.last() - places.first()) > 1f, "goes nowhere: $places")
        assertNeverJumps(places)
    }

    private fun assertAtOnce(places: List<Float>) = assertTrue(places.distinct().size <= 2, "moves: $places")

    private fun edge() = rule.onNodeWithText("Above").fetchSemanticsNode().positionInRoot

    /* Within the panel, which a sheet makes higher for what comes. */
    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y - edge().y
    private fun settings() = pills("Settings").single().positionInRoot - edge()
    private fun pills(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes()

    private fun offerBoth() {
        first = first.copy(stops = StopReach.SPEAKER, canReceiveQueue = true)
    }

    private fun offerNone() {
        first = first.copy(stops = null, canReceiveQueue = false)
    }

    private fun gliding(change: () -> Unit) {
        val before = top("Second") to settings()
        val sheet = edge().y
        change()
        val edges = mutableListOf(sheet)
        val frames = eachFrame {
            edges += edge().y
            top("Second") to settings()
        }
        assertNeverJumps(edges)
        assertGlides(listOf(before.first) + frames.map { it.first })
        assertNeverJumps(listOf(before.second.x) + frames.map { it.second.x })
        assertGlides(listOf(before.second.y) + frames.map { it.second.y })
    }

    @Test
    fun aSpeakersNewButtonsPushTheOthersOnAndGiveTheRoomBack() {
        showSpeakers()
        gliding(::offerBoth)
        assertEquals(1, pills("Move music here").size)
        gliding(::offerNone)
        assertEquals(0, pills("Stop").size + pills("Move music here").size)
    }

    @Test
    fun aSpeakersButtonsTurnBackMidway() {
        showSpeakers()
        val rest = top("Second")
        offerBoth()
        repeat(6) { rule.mainClock.advanceTimeByFrame() }
        val midway = top("Second")
        offerNone()
        val back = listOf(midway) + eachFrame { top("Second") }
        assertTrue(midway > rest)
        assertTrue(abs(back[1] - midway) < 30f, "jumps: $back")
        assertEquals(rest, back.last(), 1f)
    }

    @Test
    fun aSpeakersButtonsAreThereAtOnceWithReducedEffects() {
        showSpeakers(reduced = true)
        val before = top("Second")
        offerBoth()
        assertAtOnce(listOf(before) + eachFrame { top("Second") })
    }

    @Test
    fun aButtonThatGoesHandsItsFocusToTheSpeaker() {
        showSpeakers()
        offerBoth()
        eachFrame {}
        rule.onNode(hasText("Move music here") and hasClickAction()).requestFocus()
        eachFrame {}
        offerNone()
        eachFrame {}
        rule.onNode(hasText("First") and hasClickAction()).assertIsFocused()
    }

    private val save = hasContentDescription("Save the queue as a playlist")
    private fun saveSeen() = rule.onAllNodes(save).fetchSemanticsNodes().singleOrNull()?.boundsInRoot?.width ?: 0f
    private fun clear() = rule.onNode(hasClickAction() and (hasText("Clear") or hasText("Press again to clear")))
    private fun clearWidth() = clear().fetchSemanticsNode().size.width.toFloat()

    @Test
    fun saveGivesItsRoomToTheQuestionAndTakesItBack() {
        showQueue()
        clear().requestFocus()
        eachFrame {}
        val before = saveSeen() to clearWidth()
        clear().performSemanticsAction(SemanticsActions.OnClick)
        val leaving = eachFrame { saveSeen() to clearWidth() }
        assertGlides(listOf(before.first) + leaving.map { it.first })
        assertGlides(listOf(before.second) + leaving.map { it.second })
        clear().assertIsFocused()
        rule.mainClock.advanceTimeBy(3_000)
        val coming = eachFrame { saveSeen() }
        assertEquals(before.first, coming.last(), 1f)
        clear().assertIsFocused()
    }

    @Test
    fun saveGoesAtOnceWithReducedEffects() {
        showQueue(reduced = true)
        val before = saveSeen()
        clear().performSemanticsAction(SemanticsActions.OnClick)
        assertAtOnce(listOf(before) + eachFrame { saveSeen() })
    }
}
