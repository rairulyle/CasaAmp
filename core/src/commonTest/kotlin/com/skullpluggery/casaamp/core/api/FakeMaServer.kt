package com.skullpluggery.casaamp.core.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

sealed interface Reply {
    data class Ok(val result: JsonElement?) : Reply
    data class Fail(val errorCode: Int, val details: String?) : Reply
    data class Chunked(val partials: List<JsonArray>, val last: JsonArray) : Reply
    data object Silent : Reply
}

class FakeMaServer(var helloJson: String? = HELLO_2_10_16) : MaSocketFactory {
    var refuse = false
    var sendFails = false
    var sendHangs = false
    var openCount = 0
    val received = mutableListOf<JsonObject>()
    val receivedAt = mutableListOf<Pair<String, JsonObject>>()
    val openedUrls = mutableListOf<String>()
    val refusedUrls = mutableSetOf<String>()

    /* Whether the server at this url refuses the connection for want of a client certificate. */
    var wantsCertificate: (url: String) -> Boolean = { false }

    /* The app may not use the local network, where this server is. */
    var localNetworkDenied = false

    /* The server at this url has a certificate that is not trusted. */
    var untrusted: (url: String) -> Boolean = { false }
    val helloAt = mutableMapOf<String, String?>()
    val openSocketCount get() = sockets.count { !it.closed }
    private val sockets = mutableListOf<FakeSocket>()
    private val handlers = mutableMapOf<String, (JsonObject?) -> Reply>()
    private val handlersAt = mutableMapOf<Pair<String, String>, (JsonObject?) -> Reply>()
    private var current: FakeSocket? = null

    fun on(command: String, handler: (args: JsonObject?) -> Reply) {
        handlers[command] = handler
    }

    fun onAt(url: String, command: String, handler: (args: JsonObject?) -> Reply) {
        handlersAt[url to command] = handler
    }

    suspend fun push(text: String) = checkNotNull(current) { "no open socket" }.frames.send(text)

    fun drop() {
        current?.frames?.close()
    }

    fun dropAt(url: String) = sockets.filter { it.url == url }.forEach { it.frames.close() }

    fun drop(cause: CancellationException) {
        current?.frames?.cancel(cause)
    }

    override suspend fun open(url: String): MaSocket {
        openCount++
        openedUrls += url
        if (refuse || url in refusedUrls) throw IllegalStateException("connection refused")
        if (localNetworkDenied) throw LocalNetworkDeniedException()
        if (wantsCertificate(url)) throw ClientCertificateRequiredException()
        if (untrusted(url)) throw CertificateUntrustedException()
        return FakeSocket(url).also { socket ->
            current = socket
            sockets += socket
            (if (url in helloAt) helloAt[url] else helloJson)?.let(socket.frames::trySend)
        }
    }

    private inner class FakeSocket(val url: String) : MaSocket {
        val frames = Channel<String>(Channel.UNLIMITED)
        var closed = false
        override val incoming: Flow<String> = frames.receiveAsFlow()

        override suspend fun send(text: String) {
            if (sendFails) throw IllegalStateException("send failed")
            if (sendHangs) awaitCancellation()
            val frame = maJson.parseToJsonElement(text).jsonObject
            received += frame
            receivedAt += url to frame
            val messageId = frame.getValue("message_id").jsonPrimitive.content
            val command = frame.getValue("command").jsonPrimitive.content
            val handler = handlersAt[url to command] ?: handlers[command] ?: { Reply.Fail(12, "unknown command") }
            replyFrames(messageId, handler(frame["args"] as? JsonObject)).forEach { frames.send(it) }
        }

        override suspend fun close() {
            closed = true
            frames.close()
        }
    }

    private fun replyFrames(messageId: String, reply: Reply): List<String> = when (reply) {
        is Reply.Ok -> listOf(result(messageId, reply.result, partial = false))
        is Reply.Fail -> listOf(
            buildJsonObject {
                put("message_id", messageId)
                put("error_code", reply.errorCode)
                put("details", reply.details)
            }.toString()
        )
        is Reply.Chunked ->
            reply.partials.map { result(messageId, it, partial = true) } + result(messageId, reply.last, partial = false)
        Reply.Silent -> emptyList()
    }

    private fun result(messageId: String, result: JsonElement?, partial: Boolean) = buildJsonObject {
        put("message_id", messageId)
        result?.let { put("result", it) }
        if (partial) put("partial", true)
    }.toString()

    companion object {
        const val HELLO_2_11_1 =
            """{"server_id":"srv","server_version":"2.11.1","schema_version":133,"name":"Home"}"""

        const val HELLO_2_10_16 =
            """{"server_id":"srv","server_version":"2.10.16","schema_version":65,"name":"Home"}"""
    }
}
