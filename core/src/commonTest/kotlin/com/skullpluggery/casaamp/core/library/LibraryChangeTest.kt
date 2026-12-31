package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.core.model.ProviderMapping
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryChangeTest {
    private fun item(type: MediaType, id: String = "1", provider: String = "library") =
        MediaItem(id, provider, name = id, uri = "$provider://${type.name.lowercase()}/$id", mediaType = type)

    @Test fun whatIsRemovedLeavesEveryListForEveryType() {
        MediaType.entries.forEach { type ->
            val list = listOf(item(type, "1"), item(type, "2"), item(type, "1", provider = "spotify--x"))
            assertEquals(list.drop(1), list.after(LibraryChange.Removed(list.first())), "$type: the service still has its own")
        }
    }

    @Test fun whatIsUpdatedKeepsWhatIsTheUsersOwn() {
        val shown = item(MediaType.AUDIOBOOK).copy(favorite = true, fullyPlayed = false, resumePositionMs = 5_000)
        val told = item(MediaType.AUDIOBOOK).copy(name = "Renamed", fullyPlayed = true, resumePositionMs = 0)
        assertEquals(listOf(shown.copy(name = "Renamed")), listOf(shown).after(LibraryChange.Updated(told)))
        assertEquals(false, shown.after(LibraryChange.Updated(told.copy(favorite = false)))?.favorite, "before 2.11 a like is everyone's")
    }

    @Test fun aChangeOutdatesTheListsThatCanHoldIt() {
        fun outdated(type: MediaType) = LibraryChange.Removed(item(type)).outdated.also { assertEquals(it, LibraryChange.Added(item(type)).outdated) }
        val music = setOf(LibraryKind.ARTISTS, LibraryKind.ALBUMS, LibraryKind.TRACKS)
        listOf(MediaType.ARTIST, MediaType.ALBUM, MediaType.TRACK).forEach { assertEquals(music, outdated(it)) }
        assertEquals(setOf(LibraryKind.PODCASTS), outdated(MediaType.PODCAST))
        assertEquals(setOf(LibraryKind.RADIO), outdated(MediaType.RADIO))
        assertEquals(emptySet(), LibraryChange.Updated(item(MediaType.ALBUM)).outdated)
        assertEquals(LibraryKind.entries.toSet(), LibraryChange.Unheard.outdated)
    }

    @Test fun manyChangesAtOnceAreFollowedOneByOneAndReadOnce() = runTest {
        val changes = MutableSharedFlow<LibraryChange>()
        val connections = MutableSharedFlow<Int>()
        val followed = mutableListOf<LibraryChange>()
        var reads = 0
        backgroundScope.launch { followLibrary(changes, connections, { followed += it; it !is LibraryChange.Updated }) { reads++ } }
        runCurrent()
        repeat(5) { changes.emit(LibraryChange.Removed(item(MediaType.TRACK, "$it"))) }
        runCurrent()
        assertEquals(5 to 0, followed.size to reads)
        advanceTimeBy(5_000)
        assertEquals(1, reads)
        changes.emit(LibraryChange.Updated(item(MediaType.TRACK)))
        advanceTimeBy(5_000)
        assertEquals(1, reads)
        connections.emit(2)
        advanceTimeBy(5_000)
        assertEquals(LibraryChange.Unheard to 2, followed.last() to reads)
    }

    private fun member(type: MediaType, id: String, isIn: Boolean = true) =
        item(type, id).copy(providerMappings = listOf(ProviderMapping("s$id", providerInstance = "spotify--x", inLibrary = isIn)))

    @Test fun anUpdatePutsAnItemInTheListOrTakesItOut() {
        fun podcast(id: String, isIn: Boolean = true) = member(MediaType.PODCAST, id, isIn)
        val whole = PagedList.State(listOf(podcast("1")), endReached = true, offset = 1)
        fun outdates(item: MediaItem, list: PagedList.State<MediaItem> = whole, kind: LibraryKind = LibraryKind.PODCASTS, filtered: Boolean = false) =
            LibraryChange.Updated(item).outdates(kind, list, filtered)
        assertEquals(false, outdates(podcast("1")), "it is put in place")
        assertEquals(true, outdates(podcast("1", isIn = false)))
        assertEquals(true, outdates(podcast("2")))
        assertEquals(false, outdates(podcast("2", isIn = false)))
        assertEquals(false, outdates(podcast("2"), filtered = true), "it may only not pass the filter")
        assertEquals(false, outdates(podcast("2"), whole.copy(endReached = false)), "it may be further on")
        assertEquals(false, outdates(podcast("2"), kind = LibraryKind.RADIO))
        assertEquals(false, outdates(member(MediaType.ARTIST, "2"), kind = LibraryKind.ARTISTS), "it may only have no album")
    }

    @Test fun aPageFollowsWhatItLists() {
        val artist = item(MediaType.ARTIST, "5")
        val album = item(MediaType.ALBUM, "7").copy(artists = listOf(artist))
        val track = item(MediaType.TRACK, "9").copy(album = album)
        val playlist = item(MediaType.PLAYLIST, "2")
        assertEquals(true, LibraryChange.Added(album).changesPageOf(artist))
        assertEquals(true, LibraryChange.Removed(track).changesPageOf(album))
        assertEquals(false, LibraryChange.Removed(track).changesPageOf(playlist))
        assertEquals(true, LibraryChange.Updated(playlist).changesPageOf(playlist))
        assertEquals(false, LibraryChange.Updated(album).changesPageOf(album))
        assertEquals(true, LibraryChange.Unheard.changesPageOf(album))
    }
}
