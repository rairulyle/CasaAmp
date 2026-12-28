package com.skullpluggery.casaamp.core.api

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessagesTest {
    @Test fun parsesServerHello() {
        val hello = parseIncoming(
            """{"server_id":"abc","server_version":"2.10.16","schema_version":65,
               "min_supported_schema_version":28,"name":"Home","base_url":"http://192.0.2.10:8095"}"""
        ) as Incoming.Hello
        assertEquals(ServerInfo("abc", "2.10.16", 65, "Home"), hello.server)
    }

    @Test fun parsesResultsIncludingPartialAndNull() {
        assertEquals(Incoming.Result("m1", JsonPrimitive(7), false), parseIncoming("""{"message_id":"m1","result":7}"""))
        assertTrue((parseIncoming("""{"message_id":"m1","result":[1],"partial":true}""") as Incoming.Result).partial)
        assertEquals(Incoming.Result("m2", JsonNull, false), parseIncoming("""{"message_id":"m2","result":null}"""))
        assertEquals(Incoming.Result("m3", null, false), parseIncoming("""{"message_id":"m3"}"""))
    }

    @Test fun parsesFailure() = assertEquals(
        Incoming.Failure("m1", 23, "Invalid or expired token"),
        parseIncoming("""{"message_id":"m1","error_code":23,"details":"Invalid or expired token"}"""),
    )

    @Test fun parsesEvent() {
        val event = parseIncoming("""{"event":"player_updated","object_id":"p1","data":{"volume_level":30}}""") as Incoming.Event
        assertEquals("player_updated", event.event)
        assertEquals("p1", event.objectId)
    }

    @Test fun returnsNullForWhatItCannotClassify() {
        listOf("not json", "[]", "{}", """{"message_id":5}""").forEach { assertNull(parseIncoming(it), it) }
    }

    @Test fun anErrorWithAnUnreadableCodeStillFailsItsCall() {
        assertEquals(Incoming.Failure("m1", 999, "x"), parseIncoming("""{"message_id":"m1","error_code":"not a number","details":"x"}"""))
        assertEquals(Incoming.Failure("m1", 999, null), parseIncoming("""{"message_id":"m1","error_code":{"code":1}}"""))
        assertEquals(Incoming.Failure("m1", 999, null), parseIncoming("""{"message_id":"m1","error_code":null}"""))
    }

    @Test fun malformedFramesAreIgnored() {
        listOf("""{"message_id":7,"result":1}""", """[{"message_id":"m1","result":1}]""", "").forEach { assertNull(parseIncoming(it), it) }
    }

    @Test fun encodesCommands() {
        assertEquals(
            buildJsonObject {
                put("command", "auth"); put("message_id", "m1")
                put("args", buildJsonObject { put("token", "t") })
            },
            maJson.parseToJsonElement(encodeCommand("m1", "auth", buildJsonObject { put("token", "t") })),
        )
        assertFalse("args" in maJson.parseToJsonElement(encodeCommand("m2", "players/all", null)).jsonObject)
    }

    @Test fun nestingWithoutEndIsRefused() {
        val nested = "[".repeat(100_000) + "]".repeat(100_000)
        assertFailsWith<SerializationException> { maJson.parseToJsonElement(nested) }
        assertNull(parseIncoming("""{"message_id":"m1","result":$nested}"""))
    }
}
