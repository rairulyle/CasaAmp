package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.CertificateUntrustedException
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.api.connectionFailureOf
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineConfig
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
fun <T : HttpClientEngineConfig> discoveryHttpClient(engine: HttpClientEngineFactory<T>, configure: T.() -> Unit = {}): HttpClient =
    HttpClient(engine) {
        followRedirects = false
        engine(configure)
    }

/* Asks the found address itself whether it is the server that was announced. `/info` needs no
   sign-in, so nothing stored (above all no token) is ever sent to an address the network suggested. */
suspend fun HttpClient.confirmServer(server: DiscoveredServer, timeout: Duration = confirmTimeout): Boolean =
    serverInfo(server.baseUrl, timeout)?.serverId == server.serverId

/* What the server at this address says about itself, or null if nothing there answers like one. Throws
   ClientCertificateRequiredException where the address demands a client certificate first, LocalNetworkDeniedException
   where the system keeps the app from it, and CertificateUntrustedException where its own certificate is not trusted.
   `onFailure` hears of that last one and of what else went wrong, by its kind. */
suspend fun HttpClient.serverInfo(baseUrl: String, timeout: Duration = confirmTimeout, onFailure: (ConnectionFailure) -> Unit = {}): ServerInfo? = try {
    withTimeoutOrNull(timeout) {
        prepareGet("$baseUrl/info").execute { reply ->
            val answered = reply.call.request.url
            val asked = Url(baseUrl)
            val notTheServer = { onFailure(ConnectionFailure(ConnectionTrouble.NOT_THE_SERVER, httpStatus = reply.status.value)) }
            if (answered.host != asked.host || answered.port != asked.port) return@execute Asked(null).also { notTheServer() }
            if (!reply.status.isSuccess() || (reply.contentLength() ?: 0) > MAX_INFO_BYTES) return@execute Asked(null).also { notTheServer() }
            val body = reply.bodyAsChannel().readRemaining(MAX_INFO_BYTES + 1).readByteArray()
            Asked(if (body.size <= MAX_INFO_BYTES) infoOf(body.decodeToString()) else null).also { if (it.info == null) notTheServer() }
        }
    }.also { if (it == null) onFailure(ConnectionFailure(ConnectionTrouble.TIMED_OUT)) }?.info
} catch (e: CancellationException) {
    throw e
} catch (e: ClientCertificateRequiredException) {
    throw e
} catch (e: LocalNetworkDeniedException) {
    throw e
} catch (e: Exception) {
    val failure = connectionFailureOf(e).also(onFailure)
    if (failure.trouble == ConnectionTrouble.CERTIFICATE_UNTRUSTED) throw CertificateUntrustedException(e)
    null
}

/* Tells an answer that is no server's from none in time. */
private class Asked(val info: ServerInfo?)
