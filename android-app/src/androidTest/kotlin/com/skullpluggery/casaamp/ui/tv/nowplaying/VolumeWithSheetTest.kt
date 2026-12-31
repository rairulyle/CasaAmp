package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.skullpluggery.casaamp.core.playback.VolumeTarget
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.ui.frames
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.MessageArea
import com.skullpluggery.casaamp.ui.tv.frame.PillPlace
import com.skullpluggery.casaamp.ui.tv.frame.PlayerGrows
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheet
import com.skullpluggery.casaamp.ui.tv.frame.PlayerSheetHost
import com.skullpluggery.casaamp.ui.tv.frame.VolumeIndicator
import com.skullpluggery.casaamp.ui.tv.frame.VolumeTravels
import com.skullpluggery.casaamp.ui.tv.frame.barWithPlayer
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

private const val LEAST_RUN = 40
private const val LARGEST_STEP = 0.2f

class VolumeWithSheetTest {
    @get:Rule
    val rule = screenRule()

    private val bedroom = VolumeTarget("bedroom", "Bedroom", followers = 0, grouped = false, level = 60, muted = false, canMute = true)
    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    private lateinit var sheet: PlayerSheet
    private var open by mutableStateOf(false)
    private var volume by mutableStateOf(bedroom)
    private var keys by mutableStateOf<VolumeTarget?>(null)
    private var hasRoom by mutableStateOf(true)
    private var wordsOver by mutableStateOf(false)
    private var filled = Color.Unspecified

    private fun shows(motion: Boolean = true, startsOpen: Boolean = false) {
        open = startsOpen
        rule.show(motion = motion) {
            filled = CasaTheme.colors.text
            val scope = rememberCoroutineScope()
            sheet = remember { PlayerSheet(open, scope) }
            LaunchedEffect(open) { sheet.settle(open, motion) }
            VolumeTravels(sheet, keys, inLine = sheet.inFront) { pill ->
                PlayerGrows(sheet, previewNowPlaying) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.align(Alignment.BottomCenter).width(240.dp).height(56.dp).barWithPlayer(sheet, hasPlayer = true))
                        PlayerSheetHost(sheet, panelOpen = { false }) {
                            Box(modifier = Modifier.fillMaxSize().padding(top = 40.dp)) {
                                SpeakerAndVolume(volume, bar = 96.dp.takeIf { hasRoom }, onMove = { _, _ -> }, onMute = {}) { glyph, name -> SpeakerLine("Bedroom", available = true, onClick = {}, glyph = glyph, nameModifier = name) }
                                if (wordsOver) Box(modifier = Modifier.fillMaxSize().background(CasaTheme.colors.background))
                            }
                        }
                    }
                }
                MessageArea(PillPlace(atTop = false, away = 80.dp, start = 0.dp, end = 0.dp)) { VolumeIndicator(pill, hidden = false) }
            }
        }
    }

    /* From the top, the middle of every filled bar that can be seen. */
    private fun levelsSeen(): List<Int> {
        val seen = rule.onRoot().captureToImage().toPixelMap()
        val wanted = filled.toArgb()
        val rows = (0 until seen.height).filter { y ->
            (0 until seen.width).fold(0 to 0) { (run, most), x -> if (seen[x, y].toArgb() == wanted) run + 1 to maxOf(most, run + 1) else 0 to most }.second >= LEAST_RUN
        }
        return rows.fold(emptyList<List<Int>>()) { bars, y -> if (bars.lastOrNull()?.last() == y - 1) bars.dropLast(1) + listOf(bars.last() + y) else bars + listOf(listOf(y)) }.map { it[it.size / 2] }
    }

    private fun hold(open: Float) {
        rule.runOnUiThread { sheet.pullOut(1f - open - sheet.offset) }
        rule.frames(4)
        assertEquals(open, 1f - sheet.offset, 0.001f)
    }

    private fun assertTravels(places: List<Int>) {
        val way = abs(places.last() - places.first())
        assertTrue(way > 0 && places.zipWithNext().all { (from, to) -> abs(to - from) <= way * LARGEST_STEP }, "jumps: $places")
    }

    private fun volumeSeen(): Rect = rule.onNode(slider).fetchSemanticsNode().boundsInRoot

    @Test
    fun theVolumeIsWhereTheHeldSheetHasItAndGoesBackWithIt() {
        shows()
        rule.runOnUiThread { sheet.taken(height = 1f) }
        rule.frames(4)
        fun at(open: Float) = hold(open).let { volumeSeen() }
        val opening = listOf(0.25f, 0.5f, 0.75f).map(::at)
        assertTrue(opening.zipWithNext().all { (before, after) -> after.top < before.top && after.width > before.width }, "$opening")
        assertEquals(opening.reversed().drop(1), listOf(0.5f, 0.25f).map(::at))
    }

    @Test
    fun theKeysPillIsTheVolumeOfTheHeldSheetAtEveryPlace() {
        shows()
        keys = bedroom
        rule.settle()
        val pill = levelsSeen().single()
        rule.runOnUiThread { sheet.taken(height = 1f) }
        rule.frames(4)
        fun at(open: Float) = hold(open).let { levelsSeen() }
        val ways = listOf(0.1f, 0.25f, 0.4f, 0.55f, 0.7f, 0.85f, 0.95f)
        val opening = ways.map(::at)
        assertTrue(opening.all { it.size == 1 }, "not one volume: $opening")
        assertTrue((listOf(pill) + opening.flatten()).zipWithNext().all { (before, after) -> after < before }, "$pill, $opening")
        assertEquals(opening.reversed().drop(1), ways.reversed().drop(1).map(::at))
        assertEquals(1, at(1f).size)
        assertTrue(at(0.5f).single() in at(1f).single()..pill)
    }

    @Test
    fun theVolumeOnItsWayLiesOverAllThatIsInThePlayer() {
        wordsOver = true
        shows()
        keys = bedroom
        rule.settle()
        rule.runOnUiThread { sheet.taken(height = 1f) }
        rule.frames(4)
        listOf(0.5f, 0.95f).forEach { open ->
            hold(open)
            assertEquals(1, levelsSeen().size, "at $open")
        }
    }

    @Test
    fun withoutALineThePillLeavesAsThePlayerComes() {
        hasRoom = false
        shows()
        keys = bedroom
        rule.settle()
        rule.runOnUiThread { sheet.taken(height = 1f) }
        rule.frames(4)
        hold(0.5f)
        assertEquals(emptyList(), levelsSeen())
        hold(0f)
        assertEquals(1, levelsSeen().size)
    }

    @Test
    fun thePillBecomesTheLineAndTheLineThePillInEveryFrame() {
        shows()
        keys = bedroom
        rule.settle()
        val pill = levelsSeen()
        listOf(true, false).forEach { opens ->
            open = opens
            val places = List(45) {
                rule.mainClock.advanceTimeByFrame()
                levelsSeen()
            }
            assertTrue(places.all { it.size == 1 }, "not one volume: $places")
            val way = places.flatten()
            assertTrue(way.zipWithNext().all { (from, to) -> if (opens) to <= from + 1 else to >= from - 1 }, "turns back: $way")
            assertTravels(way)
        }
        rule.settle()
        assertEquals(pill, levelsSeen())
    }

    @Test
    fun aPillThatIsStillComingSetsOutAsOneVolumeToo() {
        shows()
        keys = bedroom
        rule.frames(3)
        open = true
        val places = List(45) {
            rule.mainClock.advanceTimeByFrame()
            levelsSeen()
        }
        assertTrue(places.all { it.size <= 1 }, "more than one volume: $places")
        assertTravels(places.flatten())
    }

    @Test
    fun aPillThatSetOutArrivesAfterTheKeysAreLetGo() {
        shows()
        keys = bedroom
        rule.settle()
        open = true
        rule.frames(10)
        keys = null
        val places = List(35) {
            rule.mainClock.advanceTimeByFrame()
            levelsSeen()
        }
        assertTrue(places.all { it.size == 1 }, "not one volume: $places")
        assertTravels(places.flatten())
    }

    @Test
    fun withReducedEffectsTheLineTakesOverAtOnce() {
        shows(motion = false)
        keys = bedroom
        rule.settle()
        val pill = levelsSeen().single()
        open = true
        rule.settle()
        assertTrue(levelsSeen().single() < pill)
    }

    @Test
    fun theKeysMoveTheLineAndShowNoPillThere() {
        shows(startsOpen = true)
        val line = levelsSeen()
        val before = volumeSeen()
        keys = bedroom.copy(level = 70)
        volume = bedroom.copy(level = 70)
        val places = List(20) {
            rule.mainClock.advanceTimeByFrame()
            levelsSeen()
        }
        assertTrue(places.all { it == line }, "$line, $places")
        assertEquals(70f, rule.onNode(slider).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        assertEquals(before, volumeSeen())
    }
}
