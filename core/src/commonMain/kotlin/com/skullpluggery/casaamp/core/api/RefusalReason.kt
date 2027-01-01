package com.skullpluggery.casaamp.core.api

private const val HTTP_STATUS = "Server returned HTTP"

private val httpStatuses = mapOf(
    400 to "Bad Request",
    401 to "Unauthorized",
    403 to "Forbidden",
    404 to "Not Found",
    408 to "Request Timeout",
    409 to "Conflict",
    410 to "Gone",
    429 to "Too Many Requests",
    500 to "Internal Server Error",
    501 to "Not Implemented",
    502 to "Bad Gateway",
    503 to "Service Unavailable",
    504 to "Gateway Timeout",
).map { (status, phrase) -> "$HTTP_STATUS $status: $phrase" }

/* A missing key can also be a speaker's name or id, so only names of fields YouTube answers with pass. */
private val missingKeys = listOf(
    "author", "channelId", "lengthSeconds", "microformat", "microformatDataRenderer", "playabilityStatus", "status", "thumbnail", "thumbnails", "title", "videoId",
).map { "'$it'" }

private val fixedMessages = listOf(
    "An error occurred while processing audio",
    "Invalid or unsupported command",
    "Login failed. Please check your credentials and try again",
    "Rate limit reached. Please try again later",
    "Retries exhausted. The operation could not be completed",
    "The command to the player failed",
    "The player is not available",
    "The provider denied this action due to insufficient permissions",
    "The provider is currently unavailable",
    "The queue is empty",
    "The requested media item could not be found",
    "There is nothing to play here",
    "This action is currently unavailable",
    "This is not available on any of your music sources",
    "This media item cannot be played",
    "This resource is currently in use elsewhere",
    "This resource is temporarily unavailable. Please try again later",
    "You do not have permission to perform this action",
)

private val sentences = (httpStatuses + fixedMessages).associateBy { "$it." }

/**
 * Why the server refused a command, for the log: a text from the lists above, or null for any other, which could name a
 * speaker, an item or an address. What a music service says after its HTTP status, on lines of its own, is left out.
 */
internal fun refusalReasonOf(details: String?): String? {
    val text = details ?: return null
    return text.takeIf(missingKeys::contains) ?: sentences[text] ?: sentences[text.substringBefore('\n')]?.takeIf(httpStatuses::contains)
}
