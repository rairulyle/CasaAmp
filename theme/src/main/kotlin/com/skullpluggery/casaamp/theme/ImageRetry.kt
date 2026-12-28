package com.skullpluggery.casaamp.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The number of the server connection in use; null without one. */
val LocalConnection = compositionLocalOf<Int?> { null }

/** An image that failed is asked for once more on each new connection: the server may just have been restarting. */
@Stable
class ImageRetry internal constructor(connection: Int?) {
    /** The connection the image was last asked for on. The request is keyed by it. */
    var askedOn by mutableStateOf(connection)
        private set

    /** Set by whoever loads the image; false again once it is asked for anew. */
    var failed by mutableStateOf(false)

    internal fun connected(connection: Int?) {
        if (!failed || connection == null || connection == askedOn) return
        askedOn = connection
        failed = false
    }
}

@Composable
fun rememberImageRetry(image: Any?): ImageRetry {
    val connection = LocalConnection.current
    val retry = remember(image) { ImageRetry(connection) }
    LaunchedEffect(retry, retry.failed, connection) { retry.connected(connection) }
    return retry
}
