package com.skullpluggery.casaamp.ui.tv.search

import android.content.Intent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchRequestTest {
    @Test
    fun theSearchKeyOpensSearchOnceAndIsTakenWhole() {
        assertEquals(SearchKeyUse.Open, searchKeyUse(Key.Search, KeyEventType.KeyDown, repeats = 0))
        assertEquals(SearchKeyUse.Swallow, searchKeyUse(Key.Search, KeyEventType.KeyDown, repeats = 1))
        assertEquals(SearchKeyUse.Swallow, searchKeyUse(Key.Search, KeyEventType.KeyUp, repeats = 0))
    }

    @Test
    fun everyOtherKeyKeepsItsMeaning() =
        listOf(Key.DirectionCenter, Key.Enter, Key.Back, Key.DirectionUp, Key.Menu, Key.Assist, Key.VoiceAssist, Key.MediaPlayPause).forEach {
            assertEquals(SearchKeyUse.NotOurs, searchKeyUse(it, KeyEventType.KeyDown, repeats = 0), "$it")
        }

    @Test
    fun aSearchFromTheSystemCarriesItsWords() {
        assertEquals(SearchRequest.Text("quiet quill"), searchRequestOf(Intent.ACTION_SEARCH, " quiet quill ", fromHistory = false))
        assertEquals(SearchRequest.Field, searchRequestOf(Intent.ACTION_SEARCH, " ", fromHistory = false))
        assertEquals(SearchRequest.Field, searchRequestOf(Intent.ACTION_SEARCH, null, fromHistory = false))
    }

    @Test
    fun aPlainLaunchOrAnOldSearchAsksForNothing() {
        assertNull(searchRequestOf(Intent.ACTION_MAIN, "quill", fromHistory = false))
        assertNull(searchRequestOf(null, null, fromHistory = false))
        assertNull(searchRequestOf(Intent.ACTION_SEARCH, "quill", fromHistory = true))
    }
}
