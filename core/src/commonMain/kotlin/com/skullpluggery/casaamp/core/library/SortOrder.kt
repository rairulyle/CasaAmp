package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.session.isAtLeast
import kotlin.random.Random

/* `key` is how a choice is stored; `orderBy` is Music Assistant's own sort key, null for an order only the app makes.
   2.11 prefers `sort_field` with `sort_direction`, but still takes these keys, the only ones 2.10 knows. */
enum class SortOrder(val key: String, internal val orderBy: String? = null) {
    NAME_A_TO_Z("name_a_to_z", "sort_name"),
    NAME_Z_TO_A("name_z_to_a", "sort_name_desc"),
    NEWEST_FIRST("newest_first", "year_desc"),
    OLDEST_FIRST("oldest_first"),
    RECENTLY_ADDED("recently_added", "timestamp_added_desc"),
    MOST_PLAYED("most_played", "play_count_desc"),
    RECENTLY_PLAYED("recently_played", "last_played_desc"),
    ARTIST("artist"),
    MOST_POPULAR("most_popular"),
    RANDOM("random", "random"),
}

/* Playing something moves it in the first two, so a list read page by page can miss what moved up past the pages it has.
   Random is shuffled anew. */
val SortOrder.isReadAnewOnReturn: Boolean get() = followsPlays || this == SortOrder.RANDOM

internal val SortOrder.followsPlays: Boolean get() = this == SortOrder.MOST_PLAYED || this == SortOrder.RECENTLY_PLAYED

/* One for all the pages of a list keeps them one shuffle; null for an order that needs none. */
fun SortOrder.newSeed(): Int? = if (this == SortOrder.RANDOM) Random.nextInt(1, Int.MAX_VALUE) else null

/* Every list with an order of its own; the first of its `options` is the default. */
enum class SortSection(val key: String, vararg orders: SortOrder) {
    LIBRARY_ARTISTS(
        "library.artists",
        SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A, SortOrder.RECENTLY_ADDED, SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED,
        SortOrder.RANDOM,
    ),
    LIBRARY_ALBUMS(
        "library.albums",
        SortOrder.NAME_A_TO_Z, SortOrder.NEWEST_FIRST, SortOrder.RECENTLY_ADDED, SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED, SortOrder.ARTIST,
        SortOrder.RANDOM,
    ),
    LIBRARY_TRACKS(
        "library.tracks",
        SortOrder.NAME_A_TO_Z, SortOrder.RECENTLY_ADDED, SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED, SortOrder.ARTIST,
        SortOrder.RANDOM,
    ),
    LIBRARY_PLAYLISTS(
        "library.playlists",
        SortOrder.NAME_A_TO_Z, SortOrder.RECENTLY_ADDED, SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED, SortOrder.RANDOM,
    ),
    LIBRARY_RADIO("library.radio", SortOrder.NAME_A_TO_Z, SortOrder.RECENTLY_ADDED, SortOrder.RECENTLY_PLAYED, SortOrder.RANDOM),
    LIBRARY_AUDIOBOOKS("library.audiobooks", *listenedOrders),
    LIBRARY_PODCASTS("library.podcasts", *listenedOrders),
    LIBRARY_GENRES("library.genres", SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A, SortOrder.RANDOM),
    ARTIST_TRACKS("artist.tracks", SortOrder.NEWEST_FIRST, SortOrder.NAME_A_TO_Z),
    ARTIST_ALBUMS("artist.albums", *releaseOrders),
    ARTIST_EPS("artist.eps", *releaseOrders),
    ARTIST_SINGLES("artist.singles", *releaseOrders);

    val options: List<SortOrder> = orders.toList()
    val default: SortOrder get() = options.first()

    fun orderOf(key: String?): SortOrder = options.firstOrNull { it.key == key } ?: default

    /* 2.10 takes no seed and has no second page of a random list. */
    fun optionsOn(server: ServerInfo?): List<SortOrder> = if (server?.isAtLeast(VERSION_2_11) == true) options else options - SortOrder.RANDOM
}

private val listenedOrders = arrayOf(
    SortOrder.NAME_A_TO_Z, SortOrder.RECENTLY_ADDED, SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED, SortOrder.RANDOM,
)

private val releaseOrders = arrayOf(
    SortOrder.NEWEST_FIRST, SortOrder.OLDEST_FIRST, SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A, SortOrder.MOST_POPULAR,
)

/* A section as its control shows it: the order in use and those that can be chosen now. */
data class SortChoice(val section: SortSection, val order: SortOrder, val options: List<SortOrder> = section.options)

private const val LEADING_PUNCTUATION = ",.:!?([{<>)]}/`'\""
private val leadingArticles = listOf("the ", "de ", "les ", "dj ", "las ", "los ", "le ", "la ", "el ", "a ", "an ")

private val accented = mapOf(
    'a' to "àáâãäåāăą", 'c' to "çćĉċč", 'd' to "ďđ", 'e' to "èéêëēĕėęě", 'g' to "ĝğġģ", 'h' to "ĥħ",
    'i' to "ìíîïĩīĭįı", 'j' to "ĵ", 'k' to "ķ", 'l' to "ĺļľŀł", 'n' to "ñńņňŉ", 'o' to "òóôõöøōŏő",
    'r' to "ŕŗř", 's' to "śŝşšș", 't' to "ţťŧț", 'u' to "ùúûüũūŭůűų", 'w' to "ŵ", 'y' to "ýÿŷ", 'z' to "źżž",
).flatMap { (plain, marked) -> marked.map { it to plain } }.toMap()

/* Lower-case Latin letters with their accents taken off: common Kotlin has no Unicode normaliser. */
internal fun foldAccents(lower: String): String = buildString(lower.length) {
    lower.forEach { c ->
        when (c) {
            'æ' -> append("ae")
            'œ' -> append("oe")
            'ß' -> append("ss")
            else -> append(accented[c] ?: c)
        }
    }
}

/* Music Assistant's own `create_sort_name`, for an item that arrives without its `sort_name`. */
internal fun sortNameOf(name: String): String {
    val plain = foldAccents(name.trim().lowercase()).trimStart { it in LEADING_PUNCTUATION }
    val article = leadingArticles.firstOrNull { plain.startsWith(it) } ?: return plain.trim()
    return "${plain.removePrefix(article)}, $article".trim()
}

/* The server compares letters and digits alone: a sort name can come from a file's tags with capitals, or without punctuation. */
private val MediaItem.nameKey: String
    get() {
        val name = foldAccents((sortName?.takeIf { it.isNotBlank() } ?: sortNameOf(name)).lowercase())
        return name.filter { it.isLetterOrDigit() }.ifEmpty { name }
    }

private val byName = compareBy<MediaItem> { it.nameKey }

/* What the server tells of a release beside its name and year. */
internal data class ReleaseValues(val released: String? = null, val popularity: Int? = null)

private const val DATE_LENGTH = 10

/* As the server's own `release_date` order, a year alone stands for its first day. Undated ones are last either way. */
internal fun List<MediaItem>.releasesInOrder(order: SortOrder, valuesOf: (MediaItem) -> ReleaseValues = { ReleaseValues() }): List<MediaItem> {
    val day = { release: MediaItem -> valuesOf(release).released?.take(DATE_LENGTH) ?: release.year?.let { "${it.toString().padStart(4, '0')}-01-01" } }
    val undatedLast = compareBy<MediaItem> { day(it) == null }
    val byNewest = undatedLast.thenByDescending(day)
    return sortedWith(
        when (order) {
            SortOrder.OLDEST_FIRST -> undatedLast.thenBy(day).then(byName)
            SortOrder.NAME_A_TO_Z -> byName.then(byNewest)
            SortOrder.NAME_Z_TO_A -> byName.reversed().then(byNewest)
            SortOrder.MOST_POPULAR -> compareByDescending<MediaItem> { valuesOf(it).popularity ?: -1 }.then(byNewest).then(byName)
            else -> byNewest.then(byName)
        },
    )
}

private val releaseYear: (MediaItem) -> Int? = { it.year ?: it.album?.year }

/* Tracks of one year stay as the server ranks them. */
fun List<MediaItem>.artistTracksInOrder(order: SortOrder): List<MediaItem> = when (order) {
    SortOrder.NEWEST_FIRST -> sortedWith(compareBy<MediaItem> { releaseYear(it) == null }.thenByDescending(releaseYear))
    SortOrder.NAME_A_TO_Z -> sortedWith(byName)
    else -> this
}
