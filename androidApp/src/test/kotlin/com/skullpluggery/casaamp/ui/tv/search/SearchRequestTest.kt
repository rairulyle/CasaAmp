package com.skullpluggery.casaamp.ui.tv.search

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals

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
}
