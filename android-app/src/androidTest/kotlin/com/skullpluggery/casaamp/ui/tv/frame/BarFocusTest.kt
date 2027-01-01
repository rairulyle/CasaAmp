package com.skullpluggery.casaamp.ui.tv.frame

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import com.skullpluggery.casaamp.core.library.HomeRow
import com.skullpluggery.casaamp.core.playback.homeHeroOf
import com.skullpluggery.casaamp.ui.common.FocusedItem
import com.skullpluggery.casaamp.ui.common.HomeShelf
import com.skullpluggery.casaamp.ui.common.Loadable
import com.skullpluggery.casaamp.ui.common.heroShelves
import com.skullpluggery.casaamp.ui.common.previewShelfItems
import com.skullpluggery.casaamp.ui.press
import com.skullpluggery.casaamp.ui.screenRule
import com.skullpluggery.casaamp.ui.settle
import com.skullpluggery.casaamp.ui.show
import com.skullpluggery.casaamp.ui.tv.home.HomeRowsEditing
import com.skullpluggery.casaamp.ui.tv.home.HomeScreen
import com.skullpluggery.casaamp.ui.tv.home.OwnHero
import com.skullpluggery.casaamp.ui.tv.item.Playing
import com.skullpluggery.casaamp.ui.tv.nav.Destination
import org.junit.Rule
import kotlin.test.Test
import kotlin.test.assertEquals

class BarFocusTest {
    @get:Rule val rule = screenRule()

    private val frame = FrameState()
    private val rows = Loadable.Ready(listOf("One", "Two", "Three").map { HomeShelf(HomeRow(it, "recommendations", it, subtitle = null), Loadable.Ready(previewShelfItems)) })

    private fun showHome() {
        rule.show {
            CompositionLocalProvider(LocalFrame provides frame) {
                Box(Modifier.fillMaxSize()) {
                    BrowseFrame(Destination.Home, Destination.Home, onGoHome = {}, onTop = { true }) {
                        val scope = rememberCoroutineScope()
                        val focused = remember { FocusedItem(scope, artUrl = { _, _ -> null }, firstTrackArt = { null }) }
                        val hero = OwnHero(homeHeroOf(previewNowPlaying, heroShelves(rows)), silentHere = false, Playing(), focused, HomeHeroActions({}, {}, {}, {}))
                        HomeScreen(rows, topArtists = emptyList(), baseUrl = "", onItem = {}, onRow = {}, onStats = {}, editRows = HomeRowsEditing({}, { _, _ -> }), onRetry = {}, hero = hero)
                    }
                    TopBar(
                        BarFacts(Destination.Home, previewNowPlaying, position = { 0.0 }, playerShown = false, silentHere = false, offersStats = true, onPress = {}, onPrevious = {}),
                        speaker = speakerFace(notice = null, speaker = null, noSpeaker = null),
                        account = null,
                        frame = frame,
                    )
                }
            }
        }
        rule.settle()
    }

    private val focused get() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: "${node.boundsInRoot}"
    }

    private fun after(vararg keys: Int): List<String> {
        keys.forEach {
            frame.movingByKey = true
            rule.press(it)
            rule.settle()
        }
        return focused
    }

    private fun afterBack(): List<String> {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.settle()
        return focused
    }

    @Test fun downFromTheBarGoesBackToTheHero() {
        showHome()
        val hero = focused
        assertEquals(listOf("Home"), after(KEYCODE_DPAD_UP, KEYCODE_DPAD_UP))
        assertEquals(hero, after(KEYCODE_DPAD_DOWN))
    }

    @Test fun downAfterBackGoesBackToTheHero() {
        showHome()
        val hero = focused
        assertEquals(listOf("Home"), afterBack())
        assertEquals(hero, after(KEYCODE_DPAD_DOWN))
    }

    @Test fun downAfterBackFromAShelfGoesToTheHeroAtTheTop() {
        showHome()
        val hero = focused
        after(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
        assertEquals(listOf("Home"), afterBack())
        assertEquals(hero, after(KEYCODE_DPAD_DOWN))
    }
}
