package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.albumQualityOf
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.audio.listsEveryFormat
import com.skullpluggery.casaamp.core.audio.trackQualityOf
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal val LOOKUP_REST: Duration = 400.milliseconds
internal val VIEW_REST: Duration = 200.milliseconds
internal const val LOOK_AHEAD = 5
internal const val LOOKUPS_AT_ONCE = 2
internal const val KEPT_ITEMS = 1_000

private data class AccountItem(val account: String, val uri: String)

/* The last used at the end; null for an item of which nothing is known. Not a data class: a state flow drops an equal
   value, and equal maps can differ in their order. */
private class Answers(private val all: Map<AccountItem, QualityLine?> = emptyMap()) {
    operator fun contains(key: AccountItem) = key in all
    operator fun get(key: AccountItem) = all[key]
    fun with(key: AccountItem, quality: QualityLine?) =
        Answers((all - key + (key to quality)).let { if (it.size > KEPT_ITEMS) it - it.keys.first() else it })
}

private val ratedTypes = setOf(MediaType.ALBUM, MediaType.TRACK)

/* The server plays a track from the best source of its library item, which a service's own listing does not know. */
private val MediaItem.listsWhatPlays: Boolean get() = if (mediaType == MediaType.TRACK) provider == LIBRARY else listsEveryFormat

/* The places in view, then the next ones the way the list moves, nearest first. Before any came into view, as under
   a tall header, the first ones. */
internal fun placesNear(seen: IntRange, before: IntRange): List<Int> = when {
    seen.isEmpty() -> if (before.isEmpty()) (0 until LOOK_AHEAD).toList() else emptyList()
    !before.isEmpty() && seen.first < before.first -> seen + (1..LOOK_AHEAD).map { seen.first - it }
    else -> seen + (1..LOOK_AHEAD).map { seen.last + it }
}

/* The quality of an album or track. What its own listing leaves out is looked up: an album's formats on its tracks
   once it has focus, a service's track in the library already when it comes near the view. */
class ItemQualities(
    private val library: LibraryRepository,
    private val session: MaSession,
    private val providers: StateFlow<ProviderNames>,
) {
    private val kept = MutableStateFlow(Answers())
    private val running = MutableStateFlow<Set<AccountItem>>(emptySet())
    private val permits = Semaphore(LOOKUPS_AT_ONCE)

    /* What an earlier lookup found, at once. */
    fun known(item: MediaItem): QualityLine? = keyOf(item)?.let { kept.value[it] }

    /* The caller cancels this when focus moves on, so passing over an item asks the server nothing. */
    suspend fun of(item: MediaItem): QualityLine? {
        if (item.mediaType !in ratedTypes) return null
        if (item.listsWhatPlays) return listedQualityOf(item, providers.value)
        val key = keyOf(item) ?: return null
        val known = withTimeoutOrNull(LOOKUP_REST) { kept.first { key in it } } ?: return lookUp(key, item)
        return known[key].also { keep(key, it) }
    }

    /* Looks up the tracks near the view until cancelled, a few at a time and only where the list comes to rest. One
       that is still near when the list moves on is not asked for again; one that is not, is given up. */
    suspend fun follow(items: List<MediaItem?>, inView: Flow<IntRange>): Unit = coroutineScope {
        val lookups = mutableMapOf<String, Job>()
        var before = IntRange.EMPTY
        inView.distinctUntilChanged().collectLatest { seen ->
            val near = placesNear(seen, before).mapNotNull(items::getOrNull)
                .filter { it.mediaType == MediaType.TRACK && !it.listsWhatPlays }
                .associateBy { it.uri }
            before = seen
            (lookups.keys - near.keys).forEach { lookups.remove(it)?.cancel() }
            delay(VIEW_REST)
            near.filterKeys { lookups[it]?.isActive != true }.forEach { (uri, item) ->
                val key = keyOf(item)?.takeIf { it !in kept.value } ?: return@forEach
                lookups[uri] = launch { permits.withPermit { lookUp(key, item) } }
            }
        }
    }

    private fun keyOf(item: MediaItem): AccountItem? =
        session.accounts.value.firstOrNull { it.active }?.let { AccountItem(it.id, item.uri) }

    private suspend fun lookUp(key: AccountItem, item: MediaItem): QualityLine? {
        /* The kept quality names its source, so it waits for the names. */
        val names = providers.first { it != ProviderNames.NONE }
        while (key in running.getAndUpdate { it + key }) running.first { key !in it }
        return try {
            when {
                key in kept.value -> kept.value[key]
                session.state.value !is SessionState.Ready -> null
                else -> ask(item, names).also { keep(key, it) }
            }
        } catch (_: NotConnectedException) {
            null
        } finally {
            running.update { it - key }
        }
    }

    private suspend fun ask(item: MediaItem, names: ProviderNames): QualityLine? =
        if (item.mediaType == MediaType.TRACK) {
            trackQualityOf(item, unlessRefused { library.libraryItemOf(item) }, names)
        } else {
            albumQualityOf(item, unlessRefused { library.albumTracks(item.itemId, item.provider) }.orEmpty(), names)
        }

    /* A refusal is an answer and is kept; a lost connection is not, or every row near the view would keep it. */
    private suspend fun <T> unlessRefused(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    }

    private fun keep(key: AccountItem, quality: QualityLine?) = kept.update { it.with(key, quality) }
}
