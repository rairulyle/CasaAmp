package com.skullpluggery.casaamp.core.lyrics

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

class LyricsRepository(private val client: MaClient, private val decoding: CoroutineDispatcher = Dispatchers.Default) {
    private val lock = Mutex()
    private val cache = mutableMapOf<String, Lyrics>()

    suspend fun lyrics(itemId: String, provider: String): Lyrics {
        val key = "$provider/$itemId"
        lock.withLock { cache[key] }?.let { return it }
        val found = try {
            fetch(itemId, provider)
        } catch (_: MaException) {
            return Lyrics.None
        } catch (_: NotConnectedException) {
            return Lyrics.None
        }
        lock.withLock { cache[key] = found }
        return found
    }

    /* The lookup gets the track exactly as the server sent it: the server reads fields the models here do not know. */
    private suspend fun fetch(itemId: String, provider: String): Lyrics {
        val track = client.call(
            "music/tracks/get",
            buildJsonObject {
                put("item_id", itemId)
                put("provider_instance_id_or_domain", provider)
            },
        ) as? JsonObject ?: return Lyrics.None
        val metadata = track["metadata"] as? JsonObject
        val lrc = metadata?.get("lrc_lyrics").text()
        val plain = metadata?.get("lyrics").text()
        if (lrc != null || plain != null) return withContext(decoding) { lyricsOf(lrc, plain) }
        val reply = client.call("metadata/get_track_lyrics", buildJsonObject { put("track", track) }) as? JsonArray
        return withContext(decoding) { lyricsOf(lrc = reply?.getOrNull(1).text(), plain = reply?.getOrNull(0).text()) }
    }
}
