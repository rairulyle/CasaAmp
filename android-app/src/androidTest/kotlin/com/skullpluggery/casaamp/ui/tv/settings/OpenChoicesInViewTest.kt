package com.skullpluggery.casaamp.ui.tv.settings

import android.content.Context
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.ExpandableRowHeight
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.window
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val values = SettingsValues(
    session = SessionState.SignedOut(),
    displayName = null,
    accounts = AccountsViewModel.Ui(emptyList()),
    signingOut = false,
    addressCheck = AddressCheck.Idle,
    servers = ServerPickerState.Ui(),
    speakerName = "Den",
    speakerCannotConnect = false,
    colorSource = ColorSource.entries.last(),
    homeLook = HomeLook.STANDARD,
    nowPlayingLook = NowPlayingLook.entries.last(),
    lyricsLook = LyricsLook.entries.last(),
    libraryLook = LibraryLook.STANDARD,
    openNowPlayingOnPlay = true,
    showNowPlayingWhenIdle = false,
    showVolumeInPlayer = true,
    controlsStay = ControlsStay.entries.last(),
    showLyrics = true,
    reduceEffects = false,
    useAsSpeaker = true,
    matchOutput = true,
    streamFormat = StreamFormat.entries.last(),
    prefer24Bit = true,
    canPlay24Bit = true,
    speakerDelayMs = 0,
    autoSignIn = true,
    appVersion = "0.1.0",
)

private val actions = SettingsActions(
    {}, {}, { _, _ -> }, {}, {}, { true }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, null, {}, null, {}, {},
)

class OpenChoicesInViewTest {
    @get:Rule val rule = screenRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val fade get() = with(rule.density) { ExpandableRowHeight.toPx() }

    private val list get() = rule.onNode(hasScrollToIndexAction())

    private fun open(setting: Setting, fontScale: Float) {
        rule.show(window) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { SettingsScreen(values, actions, startAt = setting) }
        }
        rule.settle()
        val row = hasText(context.getString(setting.label)) and hasClickAction()
        (0 until SettingsCategory.entries.first { setting in it.settings }.groups.size).firstOrNull { group ->
            list.performSemanticsAction(SemanticsActions.ScrollToIndex) { scrollTo -> scrollTo(group) }
            rule.settle()
            rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNode(row).requestFocus()
        rule.settle()
        rule.press(KEYCODE_DPAD_CENTER)
        rule.settle()
    }

    private fun assertFocusClear(name: String) {
        val node = rule.onNode(isFocused()).fetchSemanticsNode()
        assertTrue(name in node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }, "focus is not on $name")
        val pane = list.fetchSemanticsNode().boundsInRoot
        val at = node.boundsInRoot
        assertTrue(at.height >= node.size.height - 1, "$name is cut: $at in $pane")
        assertTrue(at.bottom + fade <= pane.bottom + 1, "$name is in the fade: $at in $pane")
    }

    private fun everyChoiceIsClear(setting: Setting, choices: List<LookWords>, fontScale: Float = 1f) {
        open(setting, fontScale)
        val names = choices.map { context.getString(it.name) }
        assertFocusClear(names.last())
        listOf(KEYCODE_DPAD_UP to names.reversed(), KEYCODE_DPAD_DOWN to names).forEach { (key, way) ->
            way.drop(1).forEach { name ->
                rule.press(key)
                rule.settle()
                assertFocusClear(name)
            }
        }
    }

    @Test fun everyStreamFormat() = everyChoiceIsClear(Setting.StreamFormat, StreamFormat.entries.map { it.words })

    @Test fun everyStreamFormatInLargeText() = everyChoiceIsClear(Setting.StreamFormat, StreamFormat.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyLyricsStyle() = everyChoiceIsClear(Setting.LyricsLook, LyricsLook.entries.map { it.words })

    @Test fun everyLyricsStyleInLargeText() = everyChoiceIsClear(Setting.LyricsLook, LyricsLook.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyTimeTheButtonsHideAfter() = everyChoiceIsClear(Setting.HideButtons, ControlsStay.entries.map { it.words })

    @Test fun everyTimeTheButtonsHideAfterInLargeText() = everyChoiceIsClear(Setting.HideButtons, ControlsStay.entries.map { it.words }, fontScale = 1.5f)

    @Test fun everyLookOfNowPlaying() = everyChoiceIsClear(Setting.NowPlayingLook, NowPlayingLook.entries.map { it.words })

    @Test fun aListThatFitsShowsAllItsChoicesAtOnce() {
        open(Setting.HideButtons, fontScale = 1f)
        val pane = list.fetchSemanticsNode().boundsInRoot
        val seen = ControlsStay.entries.map { rule.onAllNodes(hasText(context.getString(it.words.name)) and hasClickAction()).fetchSemanticsNodes().last().boundsInRoot }
        assertEquals(seen, seen.filter { it.height > 0 && it.top >= pane.top && it.bottom <= pane.bottom - fade })
    }

    private fun theRowAboveIsNotCut(setting: Setting, lastAbove: Setting) {
        open(setting, fontScale = 1f)
        val pane = list.fetchSemanticsNode().boundsInRoot
        val above = rule.onAllNodes(hasText(context.getString(lastAbove.label))).fetchSemanticsNodes().filter { it.positionInRoot.x >= pane.left }
        assertEquals(emptyList(), above.filter { it.boundsInRoot.height > 0 && it.boundsInRoot.height < it.size.height - 1 }.map { it.boundsInRoot })
    }

    @Test fun noCutRowShowsOverTheLyrics() = theRowAboveIsNotCut(Setting.ShowLyrics, lastAbove = Setting.VolumeInPlayer)

    @Test fun noCutRowShowsOverTheServer() = theRowAboveIsNotCut(Setting.Server, lastAbove = Setting.AutoSignIn)
}
