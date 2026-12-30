package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/* A Music Assistant 2.10 that lets a browser sign in at a Home Assistant. */
class FakeSignInServer : MaSocketFactory {
    var returnUrl: String? = null

    override suspend fun open(url: String): MaSocket {
        val frames = Channel<String>(Channel.UNLIMITED)
        frames.trySend("""{"server_id":"srv","server_version":"2.10.16","schema_version":65,"name":"Home"}""")
        return object : MaSocket {
            override val incoming: Flow<String> = frames.receiveAsFlow()

            override suspend fun send(text: String) {
                val frame = Json.parseToJsonElement(text).jsonObject
                val id = frame.getValue("message_id").jsonPrimitive.content
                if (frame.getValue("command").jsonPrimitive.content == "auth/authorization_url") {
                    returnUrl = frame.getValue("args").jsonObject.getValue("return_url").jsonPrimitive.content
                    frames.trySend("""{"message_id":"$id","result":{"authorization_url":"https://ha.example.com/authorize"}}""")
                } else {
                    frames.trySend("""{"message_id":"$id","error_code":12,"details":"unknown"}""")
                }
            }

            override suspend fun close() {
                frames.close()
            }
        }
    }
}
