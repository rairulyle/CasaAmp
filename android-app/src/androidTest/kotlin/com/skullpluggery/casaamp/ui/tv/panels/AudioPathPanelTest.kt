package com.skullpluggery.casaamp.ui.tv.panels

import android.content.res.Configuration
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.skullpluggery.casaamp.core.audio.LocalStage
import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason
import com.skullpluggery.casaamp.core.audio.OutputDevice
import com.skullpluggery.casaamp.core.audio.OutputFormat
import com.skullpluggery.casaamp.core.audio.OutputRoute
import com.skullpluggery.casaamp.core.audio.PathFix
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.PlayingTrack
import com.skullpluggery.casaamp.core.audio.ServerSetting
import com.skullpluggery.casaamp.core.audio.audioPathOf
import com.skullpluggery.casaamp.core.model.AudioFidelity
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.AudioProcessing
import com.skullpluggery.casaamp.core.model.AudioQuality
import com.skullpluggery.casaamp.core.model.CrossfadeMode
import com.skullpluggery.casaamp.core.model.MeasurementSource
import com.skullpluggery.casaamp.core.model.Normalization
import com.skullpluggery.casaamp.core.model.NormalizationMode
import com.skullpluggery.casaamp.core.model.OutputDetails
import com.skullpluggery.casaamp.core.model.QueueProcessing
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.playback.PlayingNow
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.goBack
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.frame.previewNowPlaying
import com.skullpluggery.casaamp.ui.window
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.After
import org.junit.Assume.assumeFalse
import org.junit.Rule

private const val MOST_PRESSES = 40
private val cards = listOf("Output", "Changes", "Source", "Music Assistant", "Delivery", "Audio settings")

private val source = AudioFormat("flac", 96_000, 24)
private val sent = AudioFormat("flac", 48_000, 24)
private val normalization = Normalization(NormalizationMode.MEASUREMENT_ONLY, MeasurementSource.TRACK, targetLufs = -17.0, measuredLufs = -10.8, appliedGainDb = -6.2)

private val details = StreamDetails(
    provider = "files",
    audioFormat = source,
    audioProcessing = AudioProcessing(
        AudioFidelity(AudioQuality.HI_RES),
        QueueProcessing(AudioFormat("f32le", 96_000, 32), normalization, crossfadeMode = CrossfadeMode.STANDARD_CROSSFADE),
        listOf(OutputDetails(listOf("den"), outputFormat = sent, fidelity = AudioFidelity(AudioQuality.HI_RES, bitPerfect = false))),
    ),
    duration = 193.0,
    size = 60_000_000.0,
    loudness = -10.8,
    albumLoudness = -9.4,
)

class AudioPathPanelTest {
    @get:Rule
    val rule = screenRule()

    private var closed = 0
    private val fixed = mutableListOf<PathFix>()

    /* A sheet is a window of its own, which takes its text's scale from the activity and not from what it is composed in. */
    private fun scaleText(scale: Float) = rule.runOnUiThread {
        val resources = rule.activity.resources
        @Suppress("DEPRECATION")
        resources.updateConfiguration(Configuration(resources.configuration).apply { fontScale = scale }, resources.displayMetrics)
    }

    @After fun textAsItWas() = scaleText(1f)

    private fun show(fontScale: Float = 1f, fixes: Map<NotBitPerfectReason, PathFix> = emptyMap(), layout: WindowLayout = window, touched: Boolean = false) {
        val stream = PlayingStream(details, "den", "den", "den")
        val local = LocalStage(null, OutputFormat(48_000, 24, fromDevice = true, OutputDevice("AV Receiver", OutputRoute.HDMI, 192_000, 24)), 100, muted = false, timingAdjusted = true)
        val path = audioPathOf(details, "den", "den", local, ProviderNames(mapOf("files" to "Dev Files"), emptyMap()))!!
        val playing = PlayingTrack(PlayingNow(previewNowPlaying, stream), PlayingPath(stream, local, path))
        scaleText(fontScale)
        var visible by mutableStateOf(false)
        rule.show(layout) { AudioPathPanel(visible = visible, playing = playing, fixes = fixes, message = null, onFix = { fix -> fixed += fix }, onClose = { closed++ }) }
        InstrumentationRegistry.getInstrumentation().setInTouchMode(touched)
        visible = true
        settle()
    }

    /* A window that comes is laid out before its clock goes on. */
    private fun settle() = repeat(3) {
        rule.waitForIdle()
        rule.settle()
    }

    private fun press(key: Int) {
        rule.press(key)
        rule.settle()
    }

    private fun wordsIn(node: SemanticsNode): List<SemanticsNode> =
        node.children.flatMap(::wordsIn) + listOf(node).filter { it.config.getOrNull(SemanticsProperties.Text) != null }

    private fun SemanticsNode.said() = config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }

    private fun focused() = rule.onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode()

    private fun cardInFocus() = wordsIn(focused()).map { it.said() }.firstOrNull { it in cards }

    private fun isWhole(node: SemanticsNode) = node.boundsInRoot.height >= node.size.height - 1

    /* What each stop of the focus shows, from where it is until `key` moves nothing any more. */
    private fun <T> walk(key: Int, look: () -> T): List<T> = generateSequence(Unit) {}.take(MOST_PRESSES).map {
        look().also { press(key) }
    }.toList()

    @Test
    fun everyCardTakesFocusWholeOnTheWayDownAndUp() {
        show()
        val down = walk(KEYCODE_DPAD_DOWN) { cardInFocus() to isWhole(focused()) }
        assertEquals(cards, down.map { it.first }.distinct())
        assertTrue(down.all { it.second }, "cut: ${down.filterNot { it.second }}")
        val up = walk(KEYCODE_DPAD_UP) { cardInFocus() to isWhole(focused()) }
        assertEquals(cards.reversed(), up.map { it.first }.distinct())
        assertTrue(up.all { it.second }, "cut: ${up.filterNot { it.second }}")
        assertTrue(isWhole(rule.onNode(hasText(previewNowPlaying.title), useUnmergedTree = true).fetchSemanticsNode()), "the header stays out of view")
    }

    @Test
    fun everyWordIsSeenOnTheWayDownWithTheLargestFont() {
        show(fontScale = 2f)
        assertEquals(2f, focused().layoutInfo.density.fontScale)
        val seen = walk(KEYCODE_DPAD_DOWN) { wordsIn(focused()).filter(::isWhole).map { it.said() } }.flatten().toSet()
        val all = wordsIn(generateSequence(focused()) { it.parent }.last()).map { it.said() }
        val unread = setOf("Audio path", previewNowPlaying.title, previewNowPlaying.artist)
        assertEquals(emptySet(), all.toSet() - seen - unread)
    }

    @Test
    fun aChangeIsUndoneFromItsMenuAndBackCloses() {
        val fix = PathFix.Server(ServerSetting.NORMALISATION, "den", "Den", allowed = true)
        show(fixes = mapOf(NotBitPerfectReason.Normalisation to fix))
        press(KEYCODE_DPAD_DOWN)
        assertContains(wordsIn(focused()).map { it.said() }, "Normalization")
        assertTrue(isWhole(rule.onNode(hasText("Changes"), useUnmergedTree = true).fetchSemanticsNode()), "the card's title is cut")
        press(KEYCODE_DPAD_CENTER)
        rule.onNode(hasText("Turn off normalization for Den")).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(listOf<PathFix>(fix), fixed)
        rule.goBack()
        settle()
        assertEquals(1, closed)
    }

    private fun handleTop() = rule.onNodeWithContentDescription("Drag handle").fetchSemanticsNode().boundsInWindow.top

    @Test
    fun aFingerFindsItHalfwayUpAndAScrollTakesItToTheTop() {
        val screen = window.copy(television = false)
        assumeFalse(screen.panelRisesWhole)
        show(layout = screen, touched = true)
        val height = rule.activity.window.decorView.height
        assertEquals(height / 2f, handleTop(), height * 0.05f)
        rule.onNode(hasText(previewNowPlaying.title), useUnmergedTree = true).performTouchInput { swipeUp(endY = -height / 3f) }
        settle()
        assertTrue(handleTop() < height / 4, "the sheet stays at ${handleTop()} of $height")
    }
}
