package com.skullpluggery.casaamp.ui.tv.nowplaying

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerLayersTest {
    private val open = mutableSetOf<PlayerLayer>()
    private val closed = mutableListOf<PlayerLayer>()
    private val layers = PlayerLayers { closed += PlayerLayer.Sheet }.apply {
        (PlayerLayer.entries - PlayerLayer.Sheet).forEach { layer ->
            add(layer, isOpen = { layer in open }) {
                open -= layer
                closed += layer
            }
        }
    }

    @Test fun eachGestureClosesTheTopLayerAlone() {
        open += PlayerLayer.entries
        PlayerLayer.entries.forEach { _ -> layers.close() }
        assertEquals(PlayerLayer.entries.reversed(), closed)
    }

    @Test fun thePlayerGoesOnlyWhenNothingLiesOverIt() {
        (PlayerLayer.entries - PlayerLayer.Sheet).forEach { over ->
            open += over
            assertFalse(layers.close(PlayerLayer.Sheet), "$over")
            assertTrue(layers.close(over))
        }
        assertFalse(PlayerLayer.Sheet in closed)
        assertTrue(layers.close(PlayerLayer.Sheet))
    }

    @Test fun aSecondTapOnALayerThatIsLeavingClosesNothingMore() {
        open += PlayerLayer.Lyrics
        assertTrue(layers.close(PlayerLayer.Lyrics))
        assertFalse(layers.close(PlayerLayer.Lyrics))
        assertEquals(listOf(PlayerLayer.Lyrics), closed)
    }

    @Test fun aLayerThatIsNotThereAnyMoreIsNotOnTop() {
        val remove = layers.add(PlayerLayer.More, isOpen = { true }) {}
        assertEquals(PlayerLayer.More, layers.top)
        remove()
        assertEquals(PlayerLayer.Sheet, layers.top)
    }
}
