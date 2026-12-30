package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.Incoming
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.accountEnds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/* What the server has said about how far things were listened to, over what the lists that hold them said. */
data class KnownListened(private val byUri: Map<String, Listened> = emptyMap()) {
    fun of(item: MediaItem): Listened? = item.listened?.let { byUri[item.uri] ?: it }

    internal fun with(uri: String, listened: Listened) = KnownListened(byUri + (uri to listened))
}

enum class PlayedMark { PLAYED, UNPLAYED }

/* The server keeps no such mark for a podcast as a whole. */
private val marked = setOf(MediaType.AUDIOBOOK, MediaType.PODCAST_EPISODE)

/* None for the item that is on: its speaker goes on to report where it is, over the mark. */
fun playedMarksFor(item: MediaItem, listened: Listened?, isOn: Boolean): List<PlayedMark> = when {
    isOn || item.mediaType !in marked -> emptyList()
    else -> when (listened) {
        Listened.New -> listOf(PlayedMark.PLAYED)
        is Listened.Partly -> PlayedMark.entries
        Listened.Played -> listOf(PlayedMark.UNPLAYED)
        is Listened.Playing, null -> emptyList()
    }
}

/* Each user's own. */
class ListenedLog(private val client: MaClient, session: MaSession, scope: CoroutineScope) {
    private val _known = MutableStateFlow(KnownListened())
    val known: StateFlow<KnownListened> = _known.asStateFlow()

    private val userId = MutableStateFlow<String?>(null)

    init {
        scope.launch { client.events.collect(::apply) }
        scope.launch { accountEnds(session.state, session.accounts).collect { forget() } }
        scope.launch {
            session.state.mapNotNull { (it as? SessionState.Ready)?.seq }.distinctUntilChanged().collectLatest {
                forget()
                userId.value = (attempt { client.call("auth/me") } as? JsonObject)?.text("user_id")
            }
        }
    }

    private fun forget() {
        _known.value = KnownListened()
        userId.value = null
    }

    suspend fun mark(item: MediaItem, mark: PlayedMark) {
        client.call(
            if (mark == PlayedMark.PLAYED) "music/mark_played" else "music/mark_unplayed",
            buildJsonObject {
                putJsonObject("media_item") {
                    put("item_id", item.itemId)
                    put("provider", item.provider)
                    put("name", item.name)
                    put("uri", item.uri)
                    put("media_type", item.mediaType.name.lowercase())
                }
            },
        )
        _known.update { it.with(item.uri, if (mark == PlayedMark.PLAYED) Listened.Played else Listened.New) }
    }

    /* Every user's changes are told to everyone; one without a user is for all. */
    private fun apply(event: Incoming.Event) {
        val data = (event.data as? JsonObject)?.takeIf { event.event == "playlog_updated" } ?: return
        val uri = data.text("uri") ?: return
        val whose = data.text("userid")
        if (whose != null && whose != userId.value) return
        val seconds = (data["seconds_played"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 0
        _known.update { it.with(uri, listenedOf((data["fully_played"] as? JsonPrimitive)?.booleanOrNull == true, seconds)) }
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
}
