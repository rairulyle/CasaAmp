package com.skullpluggery.casaamp.core.tags

import io.ktor.http.URLDecodeException
import io.ktor.http.decodeURLQueryComponent
import io.ktor.http.encodeURLParameter

const val TAG_SCHEME = "casaamp"

/* Whoever can touch a tag can rewrite it, so none may set a speaker louder than this. */
const val TAG_MAX_VOLUME = 60

private const val START = "$TAG_SCHEME://tag?"
private const val ITEM = "item"
private const val SPEAKER = "speaker"
private const val VOLUME = "volume"
private const val MAX_LENGTH = 1_024
private const val MAX_ITEM_LENGTH = 512
private const val MAX_SPEAKER_LENGTH = 128
private const val UNREADABLE = '\uFFFD'

/* The server would fetch or open these as an address of their own instead of looking for an item. */
private val addressSchemes = setOf("http", "https", "rtsp", "rtmp", "file")
private val itemUri = Regex("([A-Za-z0-9_-]+)://(album|playlist)/(.+)")
private val speakerId = Regex("[!-~]{1,$MAX_SPEAKER_LENGTH}")

/* What a tag holds: an item, a speaker or both. Never a server, an account or a name. */
data class PlayTag(val item: String? = null, val speaker: String? = null, val volume: Int? = null)

private fun isItem(uri: String): Boolean {
    val (provider, _, id) = itemUri.matchEntire(uri)?.destructured ?: return false
    return uri.length <= MAX_ITEM_LENGTH && provider.lowercase() !in addressSchemes &&
        uri.none { it.isISOControl() || it == UNREADABLE } && ".." !in id.split('/', '\\')
}

private fun PlayTag.checked(): PlayTag? = takeIf {
    (item != null || speaker != null) &&
        (item == null || isItem(item)) &&
        (speaker == null || speakerId.matches(speaker)) &&
        (volume == null || volume in 1..100)
}?.copy(volume = volume?.coerceAtMost(TAG_MAX_VOLUME))

/* Colons and slashes may stand as they are after the question mark, and small tags have no bytes to spare. */
private fun escaped(value: String) = value.encodeURLParameter().replace("%3A", ":").replace("%2F", "/")

private fun unescaped(value: String): String? = try {
    value.decodeURLQueryComponent()
} catch (_: URLDecodeException) {
    null
}

/** Null when it is not something a tag can hold. */
fun encodePlayTag(tag: PlayTag): String? = tag.checked()?.let { valid ->
    listOfNotNull(
        valid.item?.let { "$ITEM=${escaped(it)}" },
        valid.speaker?.let { "$SPEAKER=${escaped(it)}" },
        valid.volume?.let { "$VOLUME=$it" },
    ).joinToString("&", prefix = START)
}?.takeIf { it.length <= MAX_LENGTH }

/** Null for anything `encodePlayTag` would not write, except that a volume too loud for a tag is lowered. */
fun decodePlayTag(text: String): PlayTag? {
    if (text.length > MAX_LENGTH || !text.startsWith(START)) return null
    val parts = text.removePrefix(START).split('&').map { it.substringBefore('=') to unescaped(it.substringAfter('=', "")) }
    val values = parts.toMap()
    if (values.size != parts.size || values.keys.any { it !in setOf(ITEM, SPEAKER, VOLUME) } || null in values.values) return null
    val volume = values[VOLUME]?.let { it.toIntOrNull() ?: return null }
    return PlayTag(values[ITEM], values[SPEAKER], volume).checked()
}
