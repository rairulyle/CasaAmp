package com.skullpluggery.casaamp.core.api

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class KtorSocketFactory(private val http: HttpClient) : MaSocketFactory {
    private val handshakes = CoroutineScope(SupervisorJob())

    /* Ktor finishes the handshake in a coroutine of its own, so a caller cancelled mid-handshake
       would leave the session open; the session is closed as soon as it arrives instead. */
    override suspend fun open(url: String): MaSocket {
        val opening = handshakes.async { KtorSocket(http.webSocketSession(url)) }
        try {
            return opening.await()
        } catch (e: CancellationException) {
            opening.invokeOnCompletion { cause ->
                if (cause == null) handshakes.launch { runCatching { opening.await().close() } }
            }
            throw e
        }
    }
}

private class KtorSocket(private val session: DefaultClientWebSocketSession) : MaSocket {
    override val incoming: Flow<String> =
        session.incoming.consumeAsFlow().filterIsInstance<Frame.Text>().map { it.readText() }

    override suspend fun send(text: String) = session.send(Frame.Text(text))

    override suspend fun close() = session.close()
}
