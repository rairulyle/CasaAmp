package com.skullpluggery.casaamp.core.server

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val confirmTimeout = 2.seconds

/* Asks the found address itself whether it is the server that was announced. `/info` needs no
   sign-in, so nothing stored (above all no token) is ever sent to an address the network suggested. */
suspend fun HttpClient.confirmServer(server: DiscoveredServer, timeout: Duration = confirmTimeout): Boolean = try {
    withTimeoutOrNull(timeout) {
        val reply = get("${server.baseUrl}/info")
        reply.status.isSuccess() && infoConfirms(reply.bodyAsText(), server)
    } ?: false
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}
