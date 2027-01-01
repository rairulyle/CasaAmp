package com.skullpluggery.casaamp.core.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RefusalReasonTest {
    private fun assertWithheld(vararg texts: String?) = texts.forEach { assertNull(refusalReasonOf(it), it?.take(80)) }

    @Test fun anHttpStatusPassesWithoutWhatTheServiceAdds() {
        assertEquals("Server returned HTTP 401: Unauthorized", refusalReasonOf("Server returned HTTP 401: Unauthorized."))
        assertEquals("Server returned HTTP 401: Unauthorized", refusalReasonOf("Server returned HTTP 401: Unauthorized.\nZoë signed in at https://music.example.com"))
        assertEquals("Server returned HTTP 429: Too Many Requests", refusalReasonOf("Server returned HTTP 429: Too Many Requests.\n"))
    }

    @Test fun aMissingFieldOfYouTubePasses() = assertEquals("'microformat'", refusalReasonOf("'microformat'"))

    @Test fun aFixedMessageOfTheServerPasses() {
        assertEquals("There is nothing to play here", refusalReasonOf("There is nothing to play here."))
        assertEquals("Rate limit reached. Please try again later", refusalReasonOf("Rate limit reached. Please try again later."))
    }

    @Test fun anythingElseIsWithheld() = assertWithheld(
        null,
        "",
        "Zoë's Den is off",
        "Failed to connect to music.example.com.",
        "http://192.0.2.7:8095",
        "192.0.2.7",
        "Queue a1:b2:c3:d4:e5:f6 is not available",
        "x".repeat(100_000),
    )

    @Test fun aQuotedNameOrIdIsNoMissingField() = assertWithheld("'Kitchen'", "'living_room'", "'a1:b2:c3'", "'music.example.com'", "'microformat' of 'Kitchen'", "microformat", "'microformat'\nKitchen")

    @Test fun anAllowedTextInsideAnotherIsWithheld() = assertWithheld(
        "Kitchen: Server returned HTTP 401: Unauthorized.",
        "Kitchen\nServer returned HTTP 401: Unauthorized.",
        "Server returned HTTP 401: Unauthorized. Kitchen",
        "Server returned HTTP 401: Unauthorized by music.example.com.",
        "Server returned HTTP 401: Kitchen.",
        "Server returned HTTP 404: Unauthorized.",
        "Server returned HTTP 8095: Unauthorized.",
        "Server returned HTTP 401",
        "The queue is empty. Kitchen",
        "The queue is empty.\nKitchen",
        "Kitchen: The queue is empty.",
    )
}
