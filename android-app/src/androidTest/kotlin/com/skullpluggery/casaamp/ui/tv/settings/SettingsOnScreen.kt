package com.skullpluggery.casaamp.ui.tv.settings

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Density
import com.skullpluggery.casaamp.core.audio.StreamFormat
import com.skullpluggery.casaamp.core.playback.ControlsStay
import com.skullpluggery.casaamp.core.server.ServerPickerState
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.theme.ColorSource
import com.skullpluggery.casaamp.core.theme.HomeLook
import com.skullpluggery.casaamp.core.theme.LibraryLook
import com.skullpluggery.casaamp.core.theme.LyricsLook
import com.skullpluggery.casaamp.core.theme.NowPlayingLook
import com.skullpluggery.casaamp.ui.ScreenRule
import com.skullpluggery.casaamp.ui.common.AccountsViewModel
import com.skullpluggery.casaamp.ui.common.SettingsViewModel.AddressCheck
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.window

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
    {}, {}, { _, _ -> }, {}, {}, { true }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, null, {}, null, {}, {}, {},
)

internal val ScreenRule.settingsRows: SemanticsNodeInteraction get() = onNode(hasScrollToIndexAction())

/* Its row in the pane, opened with OK. */
internal fun ScreenRule.openSetting(setting: Setting, fontScale: Float, motion: Boolean = true) {
    show(window, motion) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { SettingsScreen(values, actions, startAt = setting) }
    }
    settle()
    val row = hasText(activity.getString(setting.label)) and hasClickAction()
    (0 until SettingsCategory.entries.first { setting in it.settings }.groups.size).firstOrNull { group ->
        settingsRows.performSemanticsAction(SemanticsActions.ScrollToIndex) { scrollTo -> scrollTo(group) }
        settle()
        onAllNodes(row).fetchSemanticsNodes().isNotEmpty()
    }
    onNode(row).requestFocus()
    settle()
    press(KEYCODE_DPAD_CENTER)
    settle()
}
