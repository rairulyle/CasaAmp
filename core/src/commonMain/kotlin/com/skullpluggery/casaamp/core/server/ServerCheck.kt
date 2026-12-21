package com.skullpluggery.casaamp.core.server

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val confirmTimeout = 2.seconds

/* A real /info reply is well under 1 KB; anything bigger is not a server and is not read further. */
private const val MAX_INFO_BYTES = 16 * 1024L

/* The address came from the network, so the check must not be sent on to wherever that address points. */
fun discoveryHttpClient(engine: HttpClientEngineFactory<*>): HttpClient = HttpClient(engine) { followRedirects = false }

/* Asks the found address itself whether it is the server that was announced. `/info` needs no
   sign-in, so nothing stored (above all no token) is ever sent to an address the network suggested. */
suspend fun HttpClient.confirmServer(server: DiscoveredServer, timeout: Duration = confirmTimeout): Boolean = try {
    withTimeoutOrNull(timeout) {
        prepareGet("${server.baseUrl}/info").execute { reply ->
            val answered = reply.call.request.url
            val asked = Url(server.baseUrl)
            if (answered.host != asked.host || answered.port != asked.port) return@execute false
            if (!reply.status.isSuccess() || (reply.contentLength() ?: 0) > MAX_INFO_BYTES) return@execute false
            val body = reply.bodyAsChannel().readRemaining(MAX_INFO_BYTES + 1).readByteArray()
            body.size <= MAX_INFO_BYTES && infoConfirms(body.decodeToString(), server)
        }
    } ?: false
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}
