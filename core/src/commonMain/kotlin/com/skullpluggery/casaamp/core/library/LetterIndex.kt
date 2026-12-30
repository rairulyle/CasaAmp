package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ServerInfo
import com.skullpluggery.casaamp.core.session.isAtLeast
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
data class LetterStart(val letter: String, val offset: Int)

private val alphabet = ('A'..'Z').map(Char::toString)

/* Music Assistant's letter for any name that starts with something else. */
private const val OTHER = "#"

private val lettered = setOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.TRACKS)
private val byName = setOf(SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A)

/* Whether the server tells where each letter begins: from 2.11, for three kinds, and only by name. */
fun hasLetterIndex(kind: LibraryKind, order: SortOrder, server: ServerInfo?): Boolean =
    kind in lettered && order in byName && server?.isAtLeast(VERSION_2_11) == true

/* The letters a list sorted by name can be gone to, in the list's own order. */
data class LetterIndex(private val starts: List<LetterStart> = emptyList()) {
    private val offered = starts.sortedBy { it.offset }.associateBy { it.letter }

    /* The whole alphabet, so that each letter keeps its place whatever the library holds; of another alphabet only what
       there is. */
    val letters: List<String> = offered.keys.toList().let { found ->
        val latin = found - OTHER
        if (found.isEmpty() || latin.any { it !in alphabet }) return@let found
        val otherFirst = found.first() == OTHER
        val descending = if (latin.size > 1) latin.first() > latin.last() else OTHER in found && !otherFirst
        val all = if (descending) alphabet.reversed() else alphabet
        when {
            OTHER !in found -> all
            otherFirst -> listOf(OTHER) + all
            else -> all + OTHER
        }
    }

    val isEmpty: Boolean get() = offered.isEmpty()

    /* One letter is where the list is already. */
    val leadsSomewhere: Boolean get() = offered.size > 1

    fun offers(letter: String): Boolean = letter in offered

    /* A letter without items stands for the next one that has some, or for the last. */
    fun startOf(letter: String): LetterStart? {
        val at = letters.indexOf(letter).takeIf { it >= 0 } ?: return null
        return letters.drop(at).firstNotNullOfOrNull(offered::get) ?: letters.take(at).asReversed().firstNotNullOfOrNull(offered::get)
    }

    /* The next letter with items after this one, or before it. */
    fun beside(letter: String, forward: Boolean): String? {
        val at = letters.indexOf(letter)
        return if (forward) letters.drop(at + 1).firstOrNull(::offers) else letters.take(at.coerceAtLeast(0)).lastOrNull(::offers)
    }

    /* The letter of what a list shows first, a row of cards at these places of the whole list. A row can hold where several
       letters begin: it is the one that was `picked`, if that begins there. */
    fun letterAt(places: IntRange, picked: String? = null): String? =
        picked?.takeIf { offered[it]?.offset in places } ?: (offered.values.lastOrNull { it.offset <= places.first } ?: offered.values.firstOrNull())?.letter
}

/* The loaded item at a place of the whole list, and not its index, which changes as more is loaded in front. Null where it
   is not loaded, or where the list would end less than `ahead` items after it, or begin less than `behind` before it, while
   there are more. */
fun <T> PagedList.State<T>.loadedAt(place: Int, ahead: Int = 0, behind: Int = 0): T? =
    (place - start)
        .takeIf { items.isNotEmpty() && place in start..<offset && (endReached || place + ahead <= offset) && (start == 0 || place - behind >= start) }
        ?.let { items[it.coerceAtMost(items.lastIndex)] }

/* The bar of an index's letters, as long as `room` allows. No letter is lower than `least`: where that leaves no place for
   all, dots stand for those between, and a finger still finds each one. */
class IndexStrip(private val letters: Int, room: Float, least: Float, most: Float) {
    /* The letters shown, by their place in the index; null is a dot. */
    val marks: List<Int?> = if (letters * least <= room) List(letters) { it } else shortened((room / least).toInt())

    val length: Float = minOf(room, marks.size * most)
    private val markLength = length / marks.size.coerceAtLeast(1)
    private val between = if (letters > 1) (length - markLength) / (letters - 1) else 0f

    fun centerOfMark(mark: Int): Float = (mark + 0.5f) * markLength

    fun centerOf(letter: Int): Float = markLength / 2 + letter * between

    fun letterAt(y: Float): Int = if (between > 0f) ((y - markLength / 2) / between).roundToInt().coerceIn(0, letters - 1) else 0

    private fun shortened(fitting: Int): List<Int?> {
        val shown = ((fitting + 1) / 2).coerceIn(minOf(letters, 2), letters)
        return List(shown * 2 - 1) { mark -> if (mark % 2 == 1) null else (mark / 2f * (letters - 1) / (shown - 1).coerceAtLeast(1)).roundToInt() }
    }
}
