package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.audio.QualityLine
import com.skullpluggery.casaamp.core.audio.albumQualityOf
import com.skullpluggery.casaamp.core.audio.listedQualityOf
import com.skullpluggery.casaamp.core.audio.listsEveryFormat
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
internal const val KEPT_ALBUMS = 300

private data class AccountAlbum(val account: String, val uri: String)

/* The quality of the album under focus, read from its tracks when the album itself does not list every source's. */
class AlbumQualities(
    private val library: LibraryRepository,
    private val session: MaSession,
    private val providers: StateFlow<ProviderNames>,
) {
    /* The last used at the end; null for an album of which nothing is known. */
    private val kept = LinkedHashMap<AccountAlbum, QualityLine?>()
    private val lock = Mutex()

    /* The caller cancels this when focus moves on, so passing over an album asks the server nothing. */
    suspend fun of(album: MediaItem): QualityLine? {
        if (album.mediaType != MediaType.ALBUM) return null
        if (album.listsEveryFormat) return listedQualityOf(album, providers.value)
        val account = session.accounts.value.firstOrNull { it.active } ?: return null
        val key = AccountAlbum(account.id, album.uri)
        lock.withLock {
            if (key in kept) return kept.remove(key).also { kept[key] = it }
        }
        delay(LOOKUP_REST)
        /* The kept quality names its source, so it waits for the names. */
        val names = providers.first { it != ProviderNames.NONE }
        if (session.state.value !is SessionState.Ready) return null
        val tracks = attempt { library.albumTracks(album.itemId, album.provider) }.orEmpty()
        return albumQualityOf(album, tracks, names).also { keep(key, it) }
    }

    private suspend fun keep(key: AccountAlbum, quality: QualityLine?) = lock.withLock {
        kept[key] = quality
        if (kept.size > KEPT_ALBUMS) kept.remove(kept.keys.first())
    }
}
