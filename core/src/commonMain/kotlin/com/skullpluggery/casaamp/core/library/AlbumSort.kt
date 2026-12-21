package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem

enum class AlbumSort(val key: String) {
    NEWEST_FIRST("newest_first"),
    OLDEST_FIRST("oldest_first"),
    NAME_A_TO_Z("name_a_to_z"),
    NAME_Z_TO_A("name_z_to_a");

    companion object {
        val default = NEWEST_FIRST

        fun fromKey(key: String?): AlbumSort = entries.firstOrNull { it.key == key } ?: default
    }
}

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

private val MediaItem.nameKey: String get() = sortName?.takeIf { it.isNotBlank() } ?: sortNameOf(name)

private val byName = compareBy<MediaItem> { it.nameKey }

private val undatedLast = compareBy<MediaItem> { it.year == null }

fun List<MediaItem>.sortedFor(sort: AlbumSort): List<MediaItem> = sortedWith(
    when (sort) {
        AlbumSort.NEWEST_FIRST -> undatedLast.thenByDescending { it.year }.then(byName)
        AlbumSort.OLDEST_FIRST -> undatedLast.thenBy { it.year }.then(byName)
        AlbumSort.NAME_A_TO_Z -> byName.thenByDescending { it.year }
        AlbumSort.NAME_Z_TO_A -> byName.reversed().thenByDescending { it.year }
    },
)
