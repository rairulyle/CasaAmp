package com.skullpluggery.casaamp.core.prefs

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.library.LibraryKind
import com.skullpluggery.casaamp.core.library.SortOrder
import com.skullpluggery.casaamp.core.library.SortSection
import com.skullpluggery.casaamp.core.session.Account
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val ADDRESS = "https://music.example.com"
private const val DEVICE_SORT = "album_sort"

private fun account(username: String, active: Boolean = false, id: String = "srv/$username") =
    Account(id, ADDRESS, username, displayName = null, avatarUrl = null, signedIn = true, active = active)

private val releaseSections = listOf(SortSection.ARTIST_ALBUMS, SortSection.ARTIST_EPS, SortSection.ARTIST_SINGLES)

class AccountPreferencesTest {
    private val settings = MapSettings()
    private val preferences = AccountPreferences(settings)
    private val demo = account("demo", active = true)
    private val guest = account("guest")

    private fun AccountPreferences.sort(account: Account, section: SortSection, order: SortOrder) = update(account.id) { it.withSort(section, order) }

    @Test fun aNewAccountHasTheDefaults() = SortSection.entries.forEach { assertEquals(it.default, preferences.of(demo.id).sort(it)) }

    @Test fun aSortBelongsToOneSectionOfOneAccountAndIsStored() {
        preferences.sort(demo, SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST)
        val again = AccountPreferences(settings)
        assertEquals(SortOrder.NEWEST_FIRST, again.of(demo.id).sort(SortSection.LIBRARY_ALBUMS))
        assertEquals(SortOrder.NAME_A_TO_Z, again.of(demo.id).sort(SortSection.LIBRARY_ARTISTS))
        assertEquals(SortOrder.NAME_A_TO_Z, again.of(guest.id).sort(SortSection.LIBRARY_ALBUMS))
    }

    @Test fun aSourceBelongsToOneAccountAndIsStored() {
        preferences.update(demo.id) { it.copy(artistSource = "spotify", librarySource = "library", searchSource = "tidal") }
        val again = AccountPreferences(settings)
        assertEquals("spotify", again.of(demo.id).artistSource)
        assertEquals("library", again.of(demo.id).librarySource)
        assertEquals("tidal", again.of(demo.id).searchSource)
        assertEquals(AccountChoices(), again.of(guest.id))
    }

    @Test fun choosingTheDefaultKeepsNothing() {
        preferences.sort(demo, SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST)
        preferences.sort(demo, SortSection.LIBRARY_ALBUMS, SortOrder.NAME_A_TO_Z)
        assertEquals(AccountChoices(), preferences.of(demo.id))
    }

    @Test fun choicesSurviveASwitchAndLeaveWithTheirAccount() {
        preferences.sort(demo, SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST)
        preferences.sort(guest, SortSection.LIBRARY_ALBUMS, SortOrder.MOST_PLAYED)
        preferences.accountsChanged(listOf(demo.copy(active = false), guest.copy(active = true)))
        assertEquals(SortOrder.NEWEST_FIRST, preferences.of(demo.id).sort(SortSection.LIBRARY_ALBUMS))

        preferences.accountsChanged(listOf(guest))
        val again = AccountPreferences(settings)
        assertEquals(AccountChoices(), again.of(demo.id))
        assertEquals(SortOrder.MOST_PLAYED, again.of(guest.id).sort(SortSection.LIBRARY_ALBUMS))
    }

    @Test fun anAccountWhoseServerIdBecomesKnownKeepsItsChoices() {
        val byAddress = account("demo", active = true, id = "$ADDRESS/demo")
        preferences.sort(byAddress, SortSection.LIBRARY_ALBUMS, SortOrder.NEWEST_FIRST)
        preferences.accountsChanged(listOf(demo))
        assertEquals(SortOrder.NEWEST_FIRST, preferences.of(demo.id).sort(SortSection.LIBRARY_ALBUMS))
        assertEquals(AccountChoices(), preferences.of(byAddress.id))
    }

    @Test fun theDevicesReleaseSortGoesToTheActiveAccountOnce() {
        settings.putString(DEVICE_SORT, "name_z_to_a")
        preferences.accountsChanged(listOf(demo, guest))
        assertEquals(List(3) { SortOrder.NAME_Z_TO_A }, releaseSections.map(preferences.of(demo.id)::sort))
        assertEquals(AccountChoices(), preferences.of(guest.id))
        assertFalse(settings.hasKey(DEVICE_SORT))

        preferences.sort(demo, SortSection.ARTIST_ALBUMS, SortOrder.OLDEST_FIRST)
        preferences.accountsChanged(listOf(demo, guest))
        assertEquals(SortOrder.OLDEST_FIRST, preferences.of(demo.id).sort(SortSection.ARTIST_ALBUMS))
    }

    @Test fun theDevicesReleaseSortWaitsForAnActiveAccount() {
        settings.putString(DEVICE_SORT, "by_mood")
        preferences.accountsChanged(listOf(guest))
        assertEquals("by_mood", settings.getStringOrNull(DEVICE_SORT))
        preferences.accountsChanged(listOf(demo, guest))
        assertEquals(SortOrder.NEWEST_FIRST, preferences.of(demo.id).sort(SortSection.ARTIST_ALBUMS))
        assertFalse(settings.hasKey(DEVICE_SORT))
    }

    @Test fun recentSearchesAreTheLastEightTheLatestFirst() {
        val searched = (1..9).fold(AccountChoices()) { choices, i -> choices.withSearch("search $i") }
        assertEquals((9 downTo 2).map { "search $it" }, searched.recentSearches)
        assertEquals(listOf("Search 5", "search 9", "search 8"), searched.withSearch("Search 5").recentSearches.take(3))
        assertEquals(8, searched.withSearch("Search 5").recentSearches.size)
    }

    @Test fun recentSearchesAreStoredPerAccount() {
        preferences.update(demo.id) { it.withSearch("quill") }
        assertEquals(listOf("quill"), AccountPreferences(settings).of(demo.id).recentSearches)
        assertEquals(emptyList(), AccountPreferences(settings).of(guest.id).recentSearches)
    }

    @Test fun theLibraryTabIsStoredPerAccount() {
        assertEquals(LibraryKind.ARTISTS, preferences.of(demo.id).libraryKind)
        preferences.update(demo.id) { it.withLibraryKind(LibraryKind.RADIO) }
        assertEquals(LibraryKind.RADIO, AccountPreferences(settings).of(demo.id).libraryKind)
        assertEquals(LibraryKind.ARTISTS, AccountPreferences(settings).of(guest.id).libraryKind)
    }

    @Test fun aChangeOfAllAccountsKeepsWhatElseTheyChose() {
        preferences.update(demo.id) { it.copy(speaker = "old", statsPeriod = "week") }
        preferences.update(guest.id) { it.copy(speaker = "kitchen") }
        preferences.updateAll { if (it.speaker == "old") it.copy(speaker = "new") else it }
        val again = AccountPreferences(settings)
        assertEquals(AccountChoices(speaker = "new", statsPeriod = "week"), again.of(demo.id))
        assertEquals("kitchen", again.of(guest.id).speaker)
    }

    @Test fun aStoredTextThatCannotBeReadGivesTheDefaults() {
        settings.putString("account_choices", "not json")
        assertEquals(AccountChoices(), AccountPreferences(settings).of(demo.id))
    }
}
