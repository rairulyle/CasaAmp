package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.api.ServerInfo
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LetterIndexTest {
    private val latin = ('A'..'Z').map(Char::toString)
    private val ascending = index("#" to 0, "A" to 4, "C" to 10, "T" to 30)
    private val descending = index("T" to 0, "C" to 11, "A" to 20, "#" to 26)

    private fun index(vararg starts: Pair<String, Int>) = LetterIndex(starts.map { (letter, offset) -> LetterStart(letter, offset) })

    @Test fun theWholeAlphabetStandsInTheListsOrder() {
        assertEquals(listOf("#") + latin, ascending.letters)
        assertEquals(latin.reversed() + "#", descending.letters)
        assertEquals(latin, index("A" to 0, "B" to 3).letters)
        assertEquals(latin.reversed() + "#", index("B" to 0, "#" to 3).letters)
    }

    @Test fun anotherAlphabetIsShownAsTheServerGivesIt() =
        assertEquals(listOf("#", "A", "Д", "Ж"), index("Ж" to 40, "#" to 0, "A" to 4, "Д" to 30).letters)

    @Test fun noLettersMakeNoIndex() {
        assertTrue(LetterIndex().isEmpty)
        assertEquals(emptyList(), LetterIndex().letters)
        assertNull(LetterIndex().startOf("A"))
        assertNull(LetterIndex().letterAt(0..0))
        assertEquals(listOf(false, false, true), listOf(LetterIndex(), index("A" to 0), ascending).map { it.leadsSomewhere })
    }

    @Test fun aLetterWithoutItemsGoesToTheNextThatHasSome() {
        assertFalse(ascending.offers("D"))
        assertEquals(LetterStart("T", 30), ascending.startOf("D"))
        assertEquals(LetterStart("C", 11), descending.startOf("D"))
        assertEquals(LetterStart("T", 30), ascending.startOf("Z"), "none follows")
        assertEquals(LetterStart("#", 0), ascending.startOf("#"))
        assertNull(ascending.startOf("Д"))
    }

    @Test fun stepsPassTheLettersWithoutItems() {
        assertEquals("T", ascending.beside("C", forward = true))
        assertEquals("A", ascending.beside("C", forward = false))
        assertNull(ascending.beside("T", forward = true))
        assertNull(ascending.beside("#", forward = false))
    }

    @Test fun aPlaceBelongsToTheLetterThatBeganBeforeIt() {
        assertEquals(listOf("#", "A", "C", "C", "T", "T"), listOf(0, 4, 10, 29, 30, 500).map { ascending.letterAt(it..it) })
        assertEquals("A", index("A" to 2).letterAt(0..0))
    }

    @Test fun aRowWhereSeveralLettersBeginIsAtThePickedOne() {
        val close = index("A" to 0, "B" to 7, "C" to 8, "D" to 20)
        assertEquals(listOf("A", "B", "C", "A"), listOf(null, "B", "C", "D").map { close.letterAt(6..11, it) })
    }

    @Test fun onlyThreeKindsByNameHaveAnIndexFrom211() {
        val server = ServerInfo("srv", "2.11.1", 65, "Home")
        assertEquals(
            listOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.TRACKS),
            LibraryKind.entries.filter { hasLetterIndex(it, SortOrder.NAME_A_TO_Z, server) },
        )
        assertEquals(listOf(SortOrder.NAME_A_TO_Z, SortOrder.NAME_Z_TO_A), SortOrder.entries.filter { hasLetterIndex(LibraryKind.ALBUMS, it, server) })
        assertFalse(hasLetterIndex(LibraryKind.ALBUMS, SortOrder.NAME_A_TO_Z, server.copy(serverVersion = "2.10.16")))
        assertFalse(hasLetterIndex(LibraryKind.ALBUMS, SortOrder.NAME_A_TO_Z, null))
    }

    @Test fun aPlaceIsLoadedOnlyWithEnoughAfterIt() {
        val page = PagedList.State((0..<96).toList(), start = 96, offset = 192)
        assertEquals(listOf(null, 0, 60, null, null), listOf(95, 96, 156, 157, 192).map { page.loadedAt(it, ahead = 36) })
        assertEquals(95, page.loadedAt(191))
        assertEquals(94, page.copy(endReached = true).loadedAt(190, ahead = 36), "nothing more to load")
        assertEquals(89, page.copy(items = (0..<90).toList(), endReached = true).loadedAt(191), "some were left out")
        assertNull(PagedList.State<Int>().loadedAt(0))
    }

    @Test fun aPlaceNearTheStartIsLoadedOnlyWithEnoughBeforeIt() {
        val page = PagedList.State((0..<96).toList(), start = 96, offset = 192)
        assertEquals(listOf(null, null, 24), listOf(96, 119, 120).map { page.loadedAt(it, behind = 24) })
        assertEquals(3, page.copy(start = 0, offset = 96).loadedAt(3, behind = 24), "nothing more to load")
    }

    @Test fun everyLetterStandsWhereAFingerFindsIt() {
        val strip = IndexStrip(27, room = 600f, least = 15f, most = 20f)
        assertEquals((0..<27).toList(), strip.marks)
        assertEquals(540f, strip.length)
        assertEquals((0..<27).toList(), (0..<27).map { strip.letterAt(strip.centerOf(it)) })
        strip.marks.indices.forEach { assertTrue(abs(strip.centerOfMark(it) - strip.centerOf(it)) < 0.01f) }
        assertEquals(listOf(0, 0, 26, 26), listOf(-50f, 0f, 539f, 900f).map(strip::letterAt))
    }

    @Test fun aShortStripShowsSomeLettersWithDotsBetween() {
        val strip = IndexStrip(27, room = 200f, least = 15f, most = 20f)
        assertEquals(listOf(0, null, 4, null, 9, null, 13, null, 17, null, 22, null, 26), strip.marks)
        assertEquals(200f, strip.length)
        assertEquals((0..<27).toList(), (0..<200).map { strip.letterAt(it.toFloat()) }.distinct(), "each is still found")
        strip.marks.forEachIndexed { mark, letter -> if (letter != null) assertEquals(letter, strip.letterAt(strip.centerOfMark(mark))) }
    }

    @Test fun aStripHoldsItsEndsInAlmostNoRoom() {
        assertEquals(listOf(0, null, 26), IndexStrip(27, room = 10f, least = 15f, most = 20f).marks)
        assertEquals(0, IndexStrip(1, room = 100f, least = 15f, most = 20f).letterAt(50f))
        assertEquals(emptyList(), IndexStrip(0, room = 100f, least = 15f, most = 20f).marks)
    }
}
