package com.skullpluggery.casaamp.core.api

/* Null when the server refuses, does not answer or cannot be reached. */
suspend fun <T> attempt(block: suspend () -> T): T? = try {
    block()
} catch (_: MaException) {
    null
} catch (_: NotConnectedException) {
    null
}
