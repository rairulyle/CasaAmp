package com.skullpluggery.casaamp.ui.common

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MenuKeysTest {
    private var presses = 0
    private val sentToPage = mutableListOf<Key>()

    private fun press(key: Key, type: KeyEventType = KeyEventType.KeyDown) = menuTakes(key, type, onPressed = { presses++ }, toPage = { sentToPage.add(key) })

    @Test
    fun everyPressCountsAsUse() {
        listOf(Key.DirectionDown, Key.DirectionCenter, Key.Back, Key.MediaPlayPause).forEach { press(it) }
        assertEquals(4, presses)
    }

    @Test
    fun aReleaseIsNoPress() {
        press(Key.DirectionDown, KeyEventType.KeyUp)
        assertEquals(0, presses)
    }

    @Test
    fun mediaAndSearchKeysGoToThePage() {
        assertTrue(press(Key.MediaPlayPause))
        assertTrue(press(Key.Search))
        assertEquals(listOf(Key.MediaPlayPause, Key.Search), sentToPage)
    }

    @Test
    fun tabStaysInTheMenu() {
        assertFalse(press(Key.Tab))
        assertEquals(emptyList(), sentToPage)
    }
}
