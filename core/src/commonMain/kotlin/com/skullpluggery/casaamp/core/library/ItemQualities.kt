package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.audio.PlayingPath
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.QualityTier
import com.skullpluggery.casaamp.core.audio.albumQualityOf
import com.skullpluggery.casaamp.core.audio.hasFormat
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.audio.listsEveryFormat
import com.skullpluggery.casaamp.core.audio.originalQualityOf
import com.skullpluggery.casaamp.core.audio.trackQualityOf
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.StreamDetails
import com.skullpluggery.casaamp.core.playback.identity
import com.skullpluggery.casaamp.core.providers.ProviderNames
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal val LOOKUP_REST: Duration = 400.milliseconds
internal val VIEW_REST: Duration = 200.milliseconds
internal const val LOOKUPS_AT_ONCE = 2
internal const val KEPT_ITEMS = 1_000

/* An answer counts only for the providers it was worked out with. */
private data class AccountItem(val account: String, val uri: String, val providers: ProviderNames)

private class Streamed(val account: String, val item: MediaItem, val details: StreamDetails)

/* The last used at the end. Not a data class: a state flow drops an equal value, and equal maps can differ in their order. */
private class Recent<K, V>(private val all: Map<K, V> = emptyMap()) {
    operator fun contains(key: K) = key in all
    operator fun get(key: K) = all[key]
    fun with(key: K, value: V) = Recent((all - key + (key to value)).let { if (it.size > KEPT_ITEMS) it - it.keys.first() else it })
    fun newest(matches: (V) -> Boolean) = all.values.lastOrNull(matches)
}

/* The server plays an item of a service from the best source of its library item, which the service's own listing does
   not know. */
private val MediaItem.listsWhatPlays: Boolean
    get() = provider == LIBRARY && if (mediaType == MediaType.TRACK) !isShortForm else listsEveryFormat

/* What a page is opened with and what other items name: it says nothing of its sources. */
private val MediaItem.isShortForm: Boolean get() = providerMappings.isEmpty() && provider != EXTERNAL

/* The source and original quality of any item, wherever it is listed: of what streams while it plays, then of what it last
   streamed as, and until either is known of what would play: what a full listing of it says, before what was looked up.
   What its own listing leaves out of that is looked up: an album's formats on its tracks, and what a service lists in
   the library. A page asks for its own item, a list for what is in view. */
class ItemQualities(
    private val library: LibraryRepository,
    private val session: MaSession,
    private val providers: StateFlow<ProviderNames>,
    private val playing: StateFlow<PlayingPath?>,
    queue: Flow<List<QueueItem>>,
    scope: CoroutineScope,
) {
    private val streams = MutableStateFlow(Recent<Pair<String, String>, Streamed>())
    private val kept = MutableStateFlow(Recent<AccountItem, QualityLine?>())
    private val credits = MutableStateFlow(Recent<Pair<String, String>, List<MediaItem>>())
    private val running = MutableStateFlow<Set<AccountItem>>(emptySet())
    private val permits = Semaphore(LOOKUPS_AT_ONCE)

    init {
        scope.launch { playing.collect { now -> now?.stream?.run { learn(item, details) } } }
        scope.launch {
            queue.distinctUntilChanged().collect { items -> items.forEach { item -> item.streamDetails?.let { learn(item.mediaItem, it) } } }
        }
    }

    /* What is known of it at once. `plays` is for the one row that stands for what plays now: it shows what comes out. */
    fun now(item: MediaItem, plays: Boolean = false): QualityLine? =
        playingPath(item)?.path?.line?.takeIf { plays } ?: streamed(item) ?: expected(item)

    /* The badge of a row or card in a list: none for what is lossy, nor for what has no quality on its page either. */
    fun badge(item: MediaItem, plays: Boolean = false): QualityTier? = now(item, plays)?.tier?.takeIf { plays || item.hasFormat }

    /* The same as it becomes known. It asks the server nothing itself: `follow` does, for the rows in view. */
    fun badges(item: MediaItem, plays: Boolean = false): Flow<QualityTier?> = changes { badge(item, plays) }

    /* `item` with its artists, where a list names it without them, as the server's played ones do: what was looked up for its
       quality says them too. */
    fun credited(item: MediaItem): MediaItem {
        val artists = item.artists.ifEmpty { account()?.let { credits.value[it to item.uri] }.orEmpty() }
        return if (artists == item.artists) item else item.copy(artists = artists)
    }

    /* The same as it becomes known. It asks the server nothing itself. */
    fun credits(item: MediaItem): Flow<MediaItem> = credits.map { credited(item) }.distinctUntilChanged()

    private fun learnCredits(uri: String, item: MediaItem) {
        val account = account() ?: return
        if (item.artists.isNotEmpty()) credits.update { it.with(account to uri, item.artists) }
    }

    /* What is known of it, and what is still found out. The caller cancels this when focus moves on, so passing over an
       item asks the server nothing. */
    fun of(item: MediaItem): Flow<QualityLine?> = channelFlow {
        launch { providers.collectLatest { if (streamed(item) == null) predict(item) } }
        changes { now(item) }.collect { send(it) }
    }

    private fun <T> changes(read: () -> T): Flow<T> = combine(playing, streams, kept, providers) { _, _, _, _ -> read() }.distinctUntilChanged()

    private fun playingPath(item: MediaItem): PlayingPath? = playing.value?.takeIf { it.stream.item?.matches(item) == true }

    private fun streamed(item: MediaItem): QualityLine? {
        val details = playingPath(item)?.stream?.details
            ?: account()?.let { account -> streams.value.newest { it.account == account && it.item.matches(item) } }?.details
        return originalQualityOf(details, providers.value)
    }

    /* The stream itself is kept, without what one speaker's settings made of it. */
    private fun learn(item: MediaItem?, details: StreamDetails) {
        val account = account() ?: return
        if (item != null) streams.update { it.with(account to item.uri, Streamed(account, item.identity, details.copy(audioProcessing = null))) }
    }

    private fun expected(item: MediaItem): QualityLine? {
        val listed = listedQualityOf(item, providers.value)
        return if (item.listsWhatPlays) listed ?: known(item) else known(item) ?: listed
    }

    internal fun known(item: MediaItem): QualityLine? = keyOf(item)?.let { kept.value[it] }

    /* So a form of it that lists less gives the same answer. */
    private fun learn(item: MediaItem, listed: QualityLine?) {
        if (listed != null && providers.value != ProviderNames.NONE) keyOf(item)?.let { keep(it, listed) }
    }

    internal suspend fun predict(item: MediaItem): QualityLine? {
        if (!item.hasFormat) return null
        if (item.listsWhatPlays) return listedQualityOf(item, providers.value).also { learn(item, it) }
        loadedProviders()
        val key = keyOf(item) ?: return null
        val known = withTimeoutOrNull(LOOKUP_REST) { kept.first { key in it } } ?: return lookUp(key, item)
        return known[key].also { keep(key, it) }
    }

    /* Looks up the items in view until cancelled, a few at a time and only where the list comes to rest. One that is
       still in view when the list moves on is not asked for again; one that is not, is given up. */
    suspend fun follow(items: List<MediaItem?>, inView: Flow<IntRange>): Unit = coroutineScope {
        loadedProviders()
        val lookups = mutableMapOf<String, Job>()
        inView.distinctUntilChanged().collectLatest { places ->
            val (told, untold) = places.mapNotNull(items::getOrNull).filter { it.hasFormat }.partition { it.listsWhatPlays }
            val asked = untold.associateBy { it.uri }
            (lookups.keys - asked.keys).forEach { lookups.remove(it)?.cancel() }
            delay(VIEW_REST)
            told.forEach {
                learn(it, listedQualityOf(it, providers.value))
                learnCredits(it.uri, it)
            }
            asked.filterKeys { lookups[it]?.isActive != true }.forEach { (uri, item) ->
                val key = keyOf(item)?.takeIf { it !in kept.value } ?: return@forEach
                lookups[uri] = launch { permits.withPermit { lookUp(key, item) } }
            }
        }
    }

    private fun account(): String? = session.accounts.value.firstOrNull { it.active }?.id

    private fun keyOf(item: MediaItem): AccountItem? = account()?.let { AccountItem(it, item.uri, providers.value) }

    /* A kept quality names its source, so it waits for the names. */
    private suspend fun loadedProviders() = providers.first { it != ProviderNames.NONE }

    private suspend fun lookUp(key: AccountItem, item: MediaItem): QualityLine? {
        while (key in running.getAndUpdate { it + key }) running.first { key !in it }
        return try {
            when {
                key in kept.value -> kept.value[key]
                session.state.value !is SessionState.Ready -> null
                else -> ask(item, key)
            }
        } catch (_: NotConnectedException) {
            null
        } finally {
            running.update { it - key }
        }
    }

    private suspend fun ask(item: MediaItem, key: AccountItem): QualityLine? {
        val full = if (item.isShortForm) unlessRefused { library.item(item.mediaType, item.itemId, item.provider) } ?: return kept.value[key] else item
        learnCredits(item.uri, full)
        return keepUnlessKnown(key, qualityOf(full, key.providers))
    }

    private suspend fun qualityOf(item: MediaItem, names: ProviderNames): QualityLine? {
        if (item.listsWhatPlays) return listedQualityOf(item, names)
        val inLibrary = if (item.provider == LIBRARY) item else unlessRefused { library.libraryItemOf(item) }
        if (item.mediaType == MediaType.TRACK) return trackQualityOf(item, inLibrary, names)
        val played = inLibrary ?: item
        if (played.listsEveryFormat) return listedQualityOf(played, names)
        return albumQualityOf(played, unlessRefused { library.albumTracks(played.itemId, played.provider) }.orEmpty(), names)
    }

    /* A refusal is an answer and is kept; a lost connection is not, or every row near the view would keep it. */
    private suspend fun <T> unlessRefused(block: suspend () -> T): T? = try {
        block()
    } catch (_: MaException) {
        null
    }

    private fun keep(key: AccountItem, quality: QualityLine?) = kept.update { it.with(key, quality) }

    /* A full listing that came while this was looked up stands. */
    private fun keepUnlessKnown(key: AccountItem, quality: QualityLine?): QualityLine? =
        kept.updateAndGet { if (key in it) it else it.with(key, quality) }[key]
}
