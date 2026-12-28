package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.attempt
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal val LOOKUP_REST: Duration = 400.milliseconds
internal const val KEPT_ITEMS = 300

private data class AccountItem(val account: String, val uri: String)

private val ratedTypes = setOf(MediaType.ALBUM, MediaType.TRACK)

/* The server plays a track from the best source of its library item, which a service's own listing does not know. */
private val MediaItem.listsWhatPlays: Boolean get() = if (mediaType == MediaType.TRACK) provider == LIBRARY else listsEveryFormat

/* The quality of the album or track under focus. What its own listing leaves out is looked up: an album's formats on
   its tracks, a service's track in the library. */
class ItemQualities(
    private val library: LibraryRepository,
    private val session: MaSession,
    private val providers: StateFlow<ProviderNames>,
) {
    /* The last used at the end; null for an item of which nothing is known. */
    private val kept = LinkedHashMap<AccountItem, QualityLine?>()
    private val lock = Mutex()

    /* The caller cancels this when focus moves on, so passing over an item asks the server nothing. */
    suspend fun of(item: MediaItem): QualityLine? {
        if (item.mediaType !in ratedTypes) return null
        if (item.listsWhatPlays) return listedQualityOf(item, providers.value)
        val account = session.accounts.value.firstOrNull { it.active } ?: return null
        val key = AccountItem(account.id, item.uri)
        lock.withLock {
            if (key in kept) return kept.remove(key).also { kept[key] = it }
        }
        delay(LOOKUP_REST)
        /* The kept quality names its source, so it waits for the names. */
        val names = providers.first { it != ProviderNames.NONE }
        if (session.state.value !is SessionState.Ready) return null
        return lookedUp(item, names).also { keep(key, it) }
    }

    private suspend fun lookedUp(item: MediaItem, names: ProviderNames): QualityLine? =
        if (item.mediaType == MediaType.TRACK) {
            trackQualityOf(item, attempt { library.libraryItemOf(item) }, names)
        } else {
            albumQualityOf(item, attempt { library.albumTracks(item.itemId, item.provider) }.orEmpty(), names)
        }

    private suspend fun keep(key: AccountItem, quality: QualityLine?) = lock.withLock {
        kept[key] = quality
        if (kept.size > KEPT_ITEMS) kept.remove(kept.keys.first())
    }
}
