package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.Settings
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.lyrics.lyricsShiftRange
import com.skullpluggery.casaamp.core.lyrics.steppedShift
import com.skullpluggery.casaamp.core.session.Account
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private const val ACCOUNT_CHOICES_KEY = "account_choices"
private const val RECENT_SEARCH_LIMIT = 8
private const val LYRICS_SHIFT_LIMIT = 100
private const val FOLDERS_TAB = "browse"
private const val DEVICE_ALBUM_SORT_KEY = "album_sort"

/* What one account chose on this device. Only what differs from a default is kept. */
@Serializable
data class AccountChoices(
    private val sorts: Map<String, String> = emptyMap(),
    val statsPeriod: String? = null,
    val recentSearches: List<String> = emptyList(),
    private val libraryTab: String? = null,
    /* The id of the speaker the user chose; null until one was. */
    val speaker: String? = null,
    /* The keys of the sources lists are narrowed to; null for all. */
    val artistSource: String? = null,
    val librarySource: String? = null,
    val searchSource: String? = null,
    /* In milliseconds by track, the last adjusted at the end. */
    private val lyricsShifts: Map<String, Int> = emptyMap(),
    /* Not chosen: whether its server had statistics when it was last connected. */
    val offeredStatistics: Boolean = false,
) {
    val libraryKind: LibraryKind get() = LibraryKind.entries.firstOrNull { it.path == libraryTab } ?: LibraryKind.ARTISTS

    fun withLibraryKind(kind: LibraryKind): AccountChoices = copy(libraryTab = kind.path)

    /* The tab beside those of the library's own kinds. */
    val browsesFolders: Boolean get() = libraryTab == FOLDERS_TAB

    fun withFolders(): AccountChoices = copy(libraryTab = FOLDERS_TAB)

    fun sort(section: SortSection): SortOrder = section.orderOf(sorts[section.key])

    /* The latest first; the same words in other capitals are the same search. */
    fun withSearch(query: String): AccountChoices =
        copy(recentSearches = (listOf(query) + recentSearches.filterNot { it.equals(query, ignoreCase = true) }).take(RECENT_SEARCH_LIMIT))

    fun lyricsShift(itemId: String, provider: String): Int = (lyricsShifts["$provider/$itemId"] ?: 0).coerceIn(lyricsShiftRange)

    fun withLyricsStep(itemId: String, provider: String, later: Boolean): AccountChoices {
        val key = "$provider/$itemId"
        val shift = steppedShift(lyricsShift(itemId, provider), later)
        val others = lyricsShifts - key
        return copy(lyricsShifts = if (shift == 0) others else (others + (key to shift)).entries.toList().takeLast(LYRICS_SHIFT_LIMIT).associate { it.toPair() })
    }

    fun withoutLyricsShift(itemId: String, provider: String): AccountChoices = copy(lyricsShifts = lyricsShifts - "$provider/$itemId")

    fun withSort(section: SortSection, order: SortOrder): AccountChoices =
        copy(sorts = if (order == section.default) sorts - section.key else sorts + (section.key to order.key))

    /* Earlier versions also sorted an artist's popular tracks. */
    internal fun withoutOldSorts(): AccountChoices = copy(sorts = sorts.filterKeys { key -> SortSection.entries.any { it.key == key } })
}

private val storedChoices = MapSerializer(String.serializer(), AccountChoices.serializer())

/* Every account's choices by `Account.id`. They are not part of the stored session, which every sign-in replaces. */
class AccountPreferences(private val settings: Settings) {
    private val all = MutableStateFlow(load())

    fun of(accountId: String): AccountChoices = all.value.of(accountId)

    fun choices(accountId: String): Flow<AccountChoices> = all.map { it.of(accountId) }.distinctUntilChanged()

    fun update(accountId: String, change: (AccountChoices) -> AccountChoices) = save { stored ->
        val changed = change(stored.of(accountId))
        if (changed == stored.of(accountId)) stored else stored + (accountId to changed)
    }

    fun updateAll(change: (AccountChoices) -> AccountChoices) = save { stored -> stored.mapValues { (_, choices) -> change(choices) } }

    /* Forgets the accounts that left this device. An account known by its address until its server's id was learned
       keeps its choices under its new id. To be called with the accounts as stored, never before they are loaded. */
    fun accountsChanged(accounts: List<Account>) {
        save { stored ->
            accounts.mapNotNull { account ->
                (stored[account.id] ?: stored["${account.baseUrl}/${account.username}"])?.let { account.id to it }
            }.toMap()
        }
        accounts.firstOrNull { it.active }?.let { adoptDeviceSort(it.id) }
    }

    /* Versions before sorts were kept per account had one order for every release section of every artist. */
    private fun adoptDeviceSort(accountId: String) {
        val key = settings.getStringOrNull(DEVICE_ALBUM_SORT_KEY) ?: return
        update(accountId) { choices ->
            listOf(SortSection.ARTIST_ALBUMS, SortSection.ARTIST_EPS, SortSection.ARTIST_SINGLES)
                .fold(choices) { copied, section -> copied.withSort(section, section.orderOf(key)) }
        }
        settings.remove(DEVICE_ALBUM_SORT_KEY)
    }

    private fun Map<String, AccountChoices>.of(accountId: String) = this[accountId] ?: AccountChoices()

    private fun load(): Map<String, AccountChoices> = settings.getStringOrNull(ACCOUNT_CHOICES_KEY)
        ?.let { runCatching { maJson.decodeFromString(storedChoices, it) }.getOrNull() }
        ?.mapValues { (_, choices) -> choices.withoutOldSorts() }
        .orEmpty()

    /* Called from more than one thread, so the write is made again when another change came in between. */
    private fun save(change: (Map<String, AccountChoices>) -> Map<String, AccountChoices>) {
        val before = all.getAndUpdate(change)
        var written = before
        while (written != all.value) {
            written = all.value
            settings.putString(ACCOUNT_CHOICES_KEY, maJson.encodeToString(storedChoices, written))
        }
    }
}
