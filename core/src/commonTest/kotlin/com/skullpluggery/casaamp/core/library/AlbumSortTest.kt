package com.skullpluggery.casaamp.core.library

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals

private fun album(name: String, year: Int?, sortName: String? = null) =
    MediaItem(itemId = name, name = name, sortName = sortName, year = year, mediaType = MediaType.ALBUM, uri = "library://album/$name")

private fun List<MediaItem>.names() = map { it.name }

class AlbumSortTest {
    private val albums = listOf(album("Middle", 2010), album("Old", 1990), album("New", 2024))

    @Test fun newestFirstIsTheDefault() {
        assertEquals(AlbumSort.NEWEST_FIRST, AlbumSort.default)
        assertEquals(AlbumSort.NEWEST_FIRST, Preferences(MapSettings()).albumSort.value)
        assertEquals(listOf("New", "Middle", "Old"), albums.sortedFor(AlbumSort.default).names())
    }

    @Test fun oldestFirstReversesTheYears() {
        assertEquals(listOf("Old", "Middle", "New"), albums.sortedFor(AlbumSort.OLDEST_FIRST).names())
    }

    @Test fun itemsWithoutAYearSortLast() {
        val withUndated = listOf(album("Undated", null)) + albums
        assertEquals("Undated", withUndated.sortedFor(AlbumSort.NEWEST_FIRST).last().name)
        assertEquals("Undated", withUndated.sortedFor(AlbumSort.OLDEST_FIRST).last().name)
    }

    @Test fun tiesFallBackToName() {
        val sameYear = listOf(album("Weather for Two", 2021), album("Attic Light", 2021), album("Undated B", null), album("Undated A", null))
        assertEquals(listOf("Attic Light", "Weather for Two", "Undated A", "Undated B"), sameYear.sortedFor(AlbumSort.NEWEST_FIRST).names())
        assertEquals(listOf("Attic Light", "Weather for Two", "Undated A", "Undated B"), sameYear.sortedFor(AlbumSort.OLDEST_FIRST).names())
    }

    @Test fun nameOrdersIgnoreCaseAndLeadingArticlesAsTheServerDoes() {
        val named = listOf(
            album("The Zebra Sessions", 2001, sortName = "zebra sessions, the"),
            album("apple orchard", 2002),
            album("Borrowed Time", 2003),
            album("An Owl", 2004),
            album("\"Quoted\"", 2005),
        )
        assertEquals(
            listOf("apple orchard", "Borrowed Time", "An Owl", "\"Quoted\"", "The Zebra Sessions"),
            named.sortedFor(AlbumSort.NAME_A_TO_Z).names(),
        )
        assertEquals(
            listOf("The Zebra Sessions", "\"Quoted\"", "An Owl", "Borrowed Time", "apple orchard"),
            named.sortedFor(AlbumSort.NAME_Z_TO_A).names(),
        )
    }

    @Test fun aStoredKeyReadsBackAndAnUnknownOneIsTheDefault() {
        AlbumSort.entries.forEach { assertEquals(it, AlbumSort.fromKey(it.key)) }
        assertEquals(AlbumSort.default, AlbumSort.fromKey("by_mood"))
        assertEquals(AlbumSort.default, AlbumSort.fromKey(null))
    }

    @Test fun anUnknownStoredChoiceReadsAsTheDefault() {
        val settings = MapSettings().apply { putString("album_sort", "by_mood") }
        assertEquals(AlbumSort.NEWEST_FIRST, Preferences(settings).albumSort.value)
    }
}
