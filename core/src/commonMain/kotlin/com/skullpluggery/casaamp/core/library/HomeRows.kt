package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.INVALID_DATA
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.decodeList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/* What the server cut short of a row is behind `LibraryRepository.fullRow`. `id` is the row's in the user's layout, `name` what
   the user or else the server calls it. A timeline's artists each have a day to remember: see `artistDayOf`. */
data class HomeRow(
    val itemId: String,
    val provider: String,
    val name: String,
    val subtitle: String?,
    val id: String = "$provider://folder/$itemId",
    val serverName: String = name,
    val isTimeline: Boolean = false,
) {
    /* One of the server's own, which it makes of the library, and not of a service. */
    val isOfLibrary: Boolean get() = provider == LIBRARY_ROWS

    /* Another pick each time it is read. */
    internal val isRandom: Boolean get() = isOfLibrary && (itemId.startsWith("random_") || itemId == "favorite_playlists")

    internal val isOfFavorites: Boolean get() = isOfLibrary && "favorite" in itemId

    internal val showsNewestEpisodes: Boolean get() = isOfLibrary && itemId == "latest_episodes"
}

private typealias LayoutEdit = (layout: HomeLayout, offered: List<String>) -> HomeLayout

/* The rows of Home for the account in use, and the only place that changes them. The layout is the server's: a change shows
   at once and is made anew on what the server has at that moment, so that one made elsewhere meanwhile stays. */
class HomeRows(
    private val client: MaClient,
    private val account: () -> String = { "" },
    private val decoding: CoroutineDispatcher = Dispatchers.Default,
) {
    private class Held(
        val account: String,
        val rows: List<RecommendationFolder> = emptyList(),
        val layout: HomeLayout = HomeLayout(),
        val edits: List<LayoutEdit> = emptyList(),
        val writes: Int = 0,
    ) {
        val offered = rows.map { it.id }
        val current = edits.fold(layout) { layout, edit -> edit(layout, offered) }

        fun with(rows: List<RecommendationFolder> = this.rows, layout: HomeLayout = this.layout, edits: List<LayoutEdit> = this.edits, writes: Int = this.writes) =
            Held(account, rows, layout, edits, writes)
    }

    private val held = MutableStateFlow<Held?>(null)
    private val writing = Mutex()
    private val _edited = MutableSharedFlow<List<HomeRow>>(extraBufferCapacity = 64)

    /* Home as a change made here leaves it, before the server knows, and as it was if the server does not take it. */
    val edited: Flow<List<HomeRow>> = _edited.asSharedFlow()

    /* All that the server offers, in the order of Home, once they were read. */
    val choices: Flow<List<HomeRowChoice>> = held.mapNotNull { now -> now?.takeIf { it.account == account() }?.run { current.choices(rows) } }

    val isArranged: Flow<Boolean> = held.map { now -> now != null && now.account == account() && now.current != HomeLayout() }

    /* The last known layout stands in for one that cannot be read. */
    suspend fun read(): List<HomeRow> = coroutineScope {
        val account = account()
        val writes = heldOf(account).writes
        val user = async { attempt { client.call("auth/me") } }
        val reply = client.call("music/recommendations")
        val layout = user.await()?.let(::homeLayoutOf)
        val rows = withContext(decoding) { decodeList<RecommendationFolder>(reply).distinctRows() }
        val now = change(account) { it.with(rows = rows, layout = layout?.takeIf { _ -> it.writes == writes } ?: it.layout) }
        now.current.arrange(rows)
    }

    /* These are false when the server did not take the change. */
    suspend fun show(id: String, shown: Boolean): Boolean = edit { layout, _ -> layout.with(id, shown) }

    suspend fun reorder(ids: List<String>): Boolean = edit { layout, offered -> layout.inOrder(ids, offered) }

    /* The name the server gives the row, or none, takes the user's own away. */
    suspend fun rename(id: String, title: String): Boolean {
        val name = title.trim().takeUnless { it.isEmpty() || it == heldOf(account()).rows.firstOrNull { row -> row.id == id }?.name }
        return edit { layout, _ -> layout.titled(id, name) }
    }

    suspend fun reset(): Boolean = edit { _, _ -> HomeLayout() }

    private suspend fun edit(edit: LayoutEdit): Boolean = withContext(NonCancellable) {
        val account = account()
        tell(change(account) { it.with(edits = it.edits + edit) })
        val saved = writing.withLock { attempt { write(account, edit) } }
        val now = change(account) { it.with(layout = saved ?: it.layout, edits = it.edits - edit, writes = it.writes + if (saved == null) 0 else 1) }
        if (saved == null) tell(now)
        saved != null
    }

    /* Both commands go over one connection: after a change of account the second must not reach the other one's user. */
    private suspend fun write(account: String, edit: LayoutEdit): HomeLayout {
        val connection = client.state.value as? ConnectionState.Connected ?: throw NotConnectedException()
        val user = client.call("auth/me", on = connection) as? JsonObject
        val preferences = user?.get("preferences") as? JsonObject
        val userId = (user?.get("user_id") as? JsonPrimitive)?.contentOrNull
        if (preferences == null || userId == null || account != account()) throw MaException(errorCode = INVALID_DATA, details = null)
        val before = homeLayoutOf(user)
        val after = edit(before, heldOf(account).offered)
        if (after == before) return after
        client.call(
            "auth/user/update",
            buildJsonObject {
                put("user_id", userId)
                put("preferences", preferences.withHomeLayout(before, after))
            },
            on = connection,
        )
        return after
    }

    private fun heldOf(account: String) = held.value?.takeIf { it.account == account } ?: Held(account)

    private fun change(account: String, change: (Held) -> Held): Held =
        held.updateAndGet { now -> change(now?.takeIf { it.account == account } ?: Held(account)) }!!

    private fun tell(now: Held) {
        _edited.tryEmit(now.current.arrange(now.rows))
    }
}
