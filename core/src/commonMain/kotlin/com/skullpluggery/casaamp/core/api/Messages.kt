@file:UseSerializers(WholeNumber::class)

package com.skullpluggery.casaamp.core.api

import com.skullpluggery.casaamp.core.model.WholeNumber
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

val maJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

@Serializable
data class ServerInfo(
    @SerialName("server_id") val serverId: String,
    @SerialName("server_version") val serverVersion: String,
    @SerialName("schema_version") val schemaVersion: Int,
    val name: String? = null,
)

sealed interface Incoming {
    data class Hello(val server: ServerInfo) : Incoming
    data class Result(val messageId: String, val result: JsonElement?, val partial: Boolean) : Incoming
    data class Failure(val messageId: String, val errorCode: Int, val details: String?) : Incoming
    data class Event(val event: String, val objectId: String?, val data: JsonElement?) : Incoming
}

/* Music Assistant's code for an error without one of its own. */
private const val UNKNOWN_ERROR = 999

fun parseIncoming(text: String): Incoming? = runCatching {
    (maJson.parseToJsonElement(text) as? JsonObject)?.let(::classify)
}.getOrNull()

private fun classify(obj: JsonObject): Incoming? {
    val messageId = obj.string("message_id")
    val event = obj.string("event")
    return when {
        messageId != null && "error_code" in obj ->
            Incoming.Failure(messageId, (obj["error_code"] as? JsonPrimitive)?.intOrNull ?: UNKNOWN_ERROR, obj.string("details"))
        messageId != null ->
            Incoming.Result(messageId, obj["result"], (obj["partial"] as? JsonPrimitive)?.booleanOrNull ?: false)
        event != null -> Incoming.Event(event, obj.string("object_id"), obj["data"])
        "server_version" in obj -> Incoming.Hello(maJson.decodeFromJsonElement(ServerInfo.serializer(), obj))
        else -> null
    }
}

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

fun encodeCommand(messageId: String, command: String, args: JsonObject?): String =
    buildJsonObject {
        put("command", command)
        put("message_id", messageId)
        args?.let { put("args", it) }
    }.toString()
