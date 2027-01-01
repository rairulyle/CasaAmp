package com.skullpluggery.casaamp.ui.tv.home

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.library.HomeRowChoice
import com.skullpluggery.casaamp.core.library.HomeRows
import com.skullpluggery.casaamp.core.playback.homeHeroOf
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.HomeRowsUi
import com.skullpluggery.casaamp.ui.common.HomeRowsViewModel
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.LocalCardActions
import com.skullpluggery.casaamp.ui.common.MediaActions
import com.skullpluggery.casaamp.ui.common.MessageTone
import com.skullpluggery.casaamp.ui.common.PlaybackMessage
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.WindowLayout
import com.skullpluggery.casaamp.ui.common.heroShelves
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.goBack
import com.skullpluggery.casaamp.ui.hold
import com.skullpluggery.casaamp.ui.phone
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.television
import com.skullpluggery.casaamp.ui.tv.frame.HomeHeroActions
import com.skullpluggery.casaamp.ui.tv.frame.MessageChip
import com.skullpluggery.casaamp.ui.tv.item.Playing
import com.skullpluggery.casaamp.ui.tv.panels.HomeRowsActions
import com.skullpluggery.casaamp.ui.tv.panels.HomeRowsPanel
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

private const val HIDE = "Hide from Home"
private const val RENAME = "Rename"
private const val EDIT = "Edit Home rows"
private const val EDIT_ROW = "Edit this row"
private const val NOT_SAVED = "Couldn't save. Home is as it was."

class HomeRowMenuTest {
    @get:Rule val rule = screenRule()

    private var rows by mutableStateOf(listOf("One", "Two", "Three").map { HomeRow(it, "recommendations", it, subtitle = null) })
    private var panel by mutableStateOf(false)
    private var renamed by mutableStateOf<String?>(null)
    private var message by mutableStateOf<PlaybackMessage?>(null)
    private val names = mutableListOf<Pair<String, String>>()

    private fun hide(id: String) {
        rows = rows.filter { it.id != id }
    }

    /* Only "Two" opens more, so the titles of the others are plain text. */
    private fun showHome(layout: WindowLayout = phone, model: HomeRowsViewModel? = null, hide: (String) -> Unit = ::hide) {
        rule.show(layout) {
            val scope = rememberCoroutineScope()
            val focused = remember { FocusedItem(scope, artUrl = { _, _ -> null }, firstTrackArt = { null }) }
            val shelves = Loadable.Ready(rows.map { HomeShelf(it, Loadable.Ready(previewShelfItems), hasMore = it.name == "Two") })
            val hero = OwnHero(homeHeroOf(null, heroShelves(Loadable.Ready(emptyList()))), silentHere = false, Playing(), focused, HomeHeroActions({}, {}, {}, {}))
            val editing = HomeRowsEditing(hide) { _, rename ->
                renamed = rename
                panel = true
            }
            val start = remember { FocusRequester() }
            LaunchedEffect(Unit) { start.requestFocus() }
            LaunchedEffect(Unit) { model?.notSaved?.collect { message = PlaybackMessage(R.string.home_rows_not_saved, MessageTone.Error) } }
            CompositionLocalProvider(LocalCardActions provides cardActions) {
                Box(Modifier.fillMaxSize().focusRequester(start)) {
                    HomeScreen(shelves, topArtists = previewShelfItems.take(1), baseUrl = "", onItem = {}, onRow = {}, onStats = {}, editRows = editing, onRetry = {}, hero = hero)
                    MessageChip(message)
                }
            }
            val actions = HomeRowsActions({}, { _, _ -> }, {}, { id, name -> names += id to name }, {})
            HomeRowsPanel(panel, HomeRowsUi(Loadable.Ready(rows.map { HomeRowChoice(it, shown = true) })), message = null, actions, onClose = { panel = false }, rename = renamed)
        }
        settle()
    }

    private val cardActions = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, PlaylistChoice({ null }, { _, _ -> }))

    /* A window that comes is laid out before its clock goes on. */
    private fun settle() = repeat(3) {
        rule.waitForIdle()
        rule.settle()
    }

    private fun holdTitle(name: String) {
        rule.onNodeWithText(name).performTouchInput { longClick() }
        settle()
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        settle()
    }

    private fun press(vararg keys: Int) = keys.forEach {
        rule.press(it)
        settle()
    }

    private fun shows(vararg texts: String) = texts.forEach { rule.onNodeWithText(it).assertExists() }

    @Test fun theButtonAtTheEndOpensThePanel() {
        rows = rows.take(1)
        showHome(television)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        rule.onNode(hasText("Customize Home") and isFocused()).assertExists()
        press(KEYCODE_DPAD_CENTER)
        shows("On Home", "Hold OK in a row on Home to hide or rename it.")
    }

    @Test fun aHeldTitleOffersWhatCanBeDoneWithItsRow() {
        showHome()
        listOf("One", "Two").forEach { name ->
            holdTitle(name)
            shows(HIDE, RENAME, EDIT)
            press(KEYCODE_BACK)
            rule.onNodeWithText(HIDE).assertDoesNotExist()
        }
    }

    @Test fun hidingTakesTheRowOffHome() {
        showHome()
        holdTitle("One")
        tap(HIDE)
        rule.onNodeWithText("One").assertDoesNotExist()
        shows("Two")
    }

    @Test fun renameOpensRightOnTheNameOfThatRowAndLeadsBackToHome() {
        showHome()
        holdTitle("Two")
        tap(RENAME)
        shows("Leave it empty to use “Two”.")
        rule.onNode(hasSetTextAction() and hasText("Two")).assertExists()
        rule.onNodeWithText("On Home").assertDoesNotExist()
        rule.goBack()
        settle()
        assertEquals(false, panel)
    }

    @OptIn(DelicateCoroutinesApi::class)
    @Test fun aRowThatCannotBeHiddenStaysAndItIsSaid() {
        val model = HomeRowsViewModel(HomeRows(MaClient({ throw NotConnectedException() }, GlobalScope)))
        showHome(model = model) { model.show(it, false) }
        holdTitle("One")
        tap(HIDE)
        shows("One", NOT_SAVED)
    }

    @Test fun theTitleTellsAScreenReaderWhatItOffers() {
        showHome()
        listOf("One", "Two").forEach { name ->
            val config = rule.onNodeWithText(name).fetchSemanticsNode().config
            assertEquals(listOf(HIDE, RENAME, EDIT), config[SemanticsActions.CustomActions].map { it.label })
            assertEquals(EDIT_ROW, config[SemanticsActions.OnLongClick].label)
        }
        val hide = rule.onNodeWithText("One").fetchSemanticsNode().config[SemanticsActions.CustomActions].first()
        rule.runOnUiThread { hide.action() }
        settle()
        rule.onNodeWithText("One").assertDoesNotExist()
    }

    @Test fun withKeysATitleThatOpensSomethingIsHeldAndOthersArePassedBy() {
        showHome(television)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_UP)
        rule.onNode(hasText("Two") and isFocused()).assertExists()
        rule.hold(KEYCODE_DPAD_CENTER)
        settle()
        rule.onNode(hasText(HIDE) and isFocused()).assertExists()
        press(KEYCODE_BACK, KEYCODE_DPAD_UP)
        rule.onNode(hasText("One") and isFocused()).assertDoesNotExist()
    }

    @Test fun withKeysACardLeadsToItsRowsMenu() {
        showHome(television)
        rule.hold(KEYCODE_DPAD_CENTER)
        settle()
        tap(EDIT_ROW)
        shows(HIDE, RENAME, EDIT)
        rule.onNode(hasText(HIDE) and isFocused()).assertExists()
        press(KEYCODE_DPAD_CENTER)
        rule.onNodeWithText("One").assertDoesNotExist()
    }

    @Test fun focusComesBackToTheTitleFromThePanel() {
        showHome(television)
        press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_UP)
        rule.hold(KEYCODE_DPAD_CENTER)
        settle()
        tap(EDIT)
        shows("Hold OK in a row on Home to hide or rename it.")
        rule.goBack()
        settle()
        assertEquals(false, panel)
        rule.onNode(hasText("Two") and isFocused()).assertExists()
    }
}
