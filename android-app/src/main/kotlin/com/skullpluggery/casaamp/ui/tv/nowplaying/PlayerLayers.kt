package com.skullpluggery.casaamp.ui.tv.nowplaying

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/* What can lie over what in now playing by touch, from the bottom up, in the order they are drawn. */
internal enum class PlayerLayer { Sheet, More, Lyrics, Picker }

/* Which layer a closing gesture closes: Back, a pull down and a handle all ask here, and only the top one ever goes.
   Whether a layer is open is read when it is asked, so a gesture right after another finds what that one left. */
@Stable
internal class PlayerLayers(private val leave: () -> Unit) {
    private class Layer(val isOpen: () -> Boolean, val close: () -> Unit)

    private val layers = mutableStateMapOf<PlayerLayer, Layer>()

    val top: PlayerLayer get() = PlayerLayer.entries.last { it == PlayerLayer.Sheet || layers[it]?.isOpen?.invoke() == true }

    /* A gesture made on a layer means that one: it closes nothing once another is on top. */
    fun close(layer: PlayerLayer = top): Boolean {
        if (layer != top) return false
        layers[layer]?.close?.invoke() ?: leave()
        return true
    }

    fun add(layer: PlayerLayer, isOpen: () -> Boolean, close: () -> Unit): () -> Unit {
        val added = Layer(isOpen, close)
        layers[layer] = added
        return { if (layers[layer] === added) layers.remove(layer) }
    }
}

/* Null on a television and in a preview, where nothing closes by touch. */
internal val LocalPlayerLayers = staticCompositionLocalOf<PlayerLayers?> { null }

@Composable
internal fun PlayerLayers?.Holds(layer: PlayerLayer, isOpen: () -> Boolean, close: () -> Unit) {
    if (this == null) return
    DisposableEffect(this, layer) {
        val remove = add(layer, isOpen, close)
        onDispose { remove() }
    }
}

/* A pull down anywhere on a layer that does not follow the finger closes it. */
@Composable
internal fun Modifier.pulledClosed(layer: PlayerLayer, layers: PlayerLayers?): Modifier {
    if (layers == null) return this
    val pull = remember { Pull() }
    return draggable(
        state = rememberDraggableState { pull.moved += it },
        orientation = Orientation.Vertical,
        onDragStarted = { pull.moved = 0f },
        onDragStopped = { if (pull.moved > 0f) layers.close(layer) },
    )
}

private class Pull {
    var moved = 0f
}
