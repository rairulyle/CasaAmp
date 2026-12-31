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
import kotlin.test.assertTrue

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
        backgroundScope.launch { followLibrary(changes, connections, { followed += it; if (it is LibraryChange.Updated) Outdated.NO else Outdated.YES }) { reads++ } }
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
        fun outdates(item: MediaItem, kind: LibraryKind = LibraryKind.PODCASTS) =
            LibraryChange.Updated(item).outdates(kind, listOf(podcast("1")), SortOrder.NAME_A_TO_Z, likedOnly = false)
        assertEquals(Outdated.NO, outdates(podcast("1")), "it is put in place")
        assertEquals(Outdated.YES, outdates(podcast("1").copy(name = "Another")), "it has another place")
        assertEquals(Outdated.YES, outdates(podcast("1", isIn = false)))
        assertEquals(Outdated.PERHAPS, outdates(podcast("2")), "it is new, or further on in a list that is not all there")
        assertEquals(Outdated.NO, outdates(podcast("2", isIn = false)))
        assertEquals(Outdated.NO, outdates(podcast("2"), kind = LibraryKind.RADIO))
        assertEquals(Outdated.PERHAPS, LibraryChange.Updated(member(MediaType.ARTIST, "2")).outdates(LibraryKind.ARTISTS, emptyList(), SortOrder.NAME_A_TO_Z, likedOnly = false))
    }

    @Test fun aLikeMovesAnItemInAndOutOfTheLikedOnes() {
        val album = member(MediaType.ALBUM, "1")
        fun of(change: LibraryChange, shown: Boolean, likedOnly: Boolean = true) =
            change.outdates(LibraryKind.ALBUMS, if (shown) listOf(album) else emptyList(), SortOrder.NAME_A_TO_Z, likedOnly)
        val liked = LibraryChange.Liked(album.copy(favorite = true))
        val unliked = LibraryChange.Liked(album.copy(favorite = null))
        assertEquals(listOf(Outdated.YES, Outdated.NO), listOf(of(liked, shown = false), of(liked, shown = true)))
        assertEquals(listOf(Outdated.NO, Outdated.YES), listOf(of(unliked, shown = false), of(unliked, shown = true)))
        assertEquals(Outdated.NO, of(unliked, shown = true, likedOnly = false))
        assertEquals(Outdated.YES, of(LibraryChange.Updated(album.copy(favorite = false)), shown = true), "as 2.10 says it")
        assertEquals(Outdated.PERHAPS, of(LibraryChange.Updated(album.copy(favorite = true)), shown = false))
    }

    @Test fun aPlayOutdatesOnlyTheOrdersThatFollowIt() {
        val played = LibraryChange.Played(item(MediaType.TRACK))
        fun outdated(kind: LibraryKind) = SortOrder.entries.filter { played.outdates(kind, emptyList(), it, likedOnly = false) != Outdated.NO }
        assertEquals(listOf(SortOrder.MOST_PLAYED, SortOrder.RECENTLY_PLAYED), outdated(LibraryKind.TRACKS))
        assertEquals(emptyList(), outdated(LibraryKind.ALBUMS))
    }

    private fun row(id: String, provider: String = "recommendations") = HomeRow(id, provider, id, null)

    @Test fun theServersOwnRowsLoseWhatLeftTheLibraryByAnyOfItsIds() {
        val removed = member(MediaType.PODCAST, "1")
        val ofService = item(MediaType.PODCAST, "s1", provider = "spotify--x")
        val episode = item(MediaType.PODCAST_EPISODE, "e1", provider = "spotify--x").copy(podcast = ofService)
        val shown = listOf(removed, ofService, episode, item(MediaType.PODCAST, "2"))
        val change = LibraryChange.Removed(removed)
        assertEquals(shown.takeLast(2), row("recently_played").after(change, shown))
        assertEquals(shown.takeLast(1), row("latest_episodes").after(change, shown))
        assertEquals(shown.drop(1), row("made_for_you", "spotify--x").after(change, shown), "the service may still have it")
        assertEquals(Outdated.YES, change.outdates(row("made_for_you", "spotify--x"), listOf(ofService)))
        assertEquals(Outdated.NO, change.outdates(row("recently_played"), shown.takeLast(1)))
    }

    @Test fun rowsAreReadAgainForWhatTheyAreOf() {
        val liked = LibraryChange.Liked(item(MediaType.TRACK).copy(favorite = true))
        assertEquals(listOf(Outdated.YES, Outdated.NO), listOf("recent_favorite_tracks", "recently_played").map { liked.outdates(row(it), emptyList()) })
        val played = LibraryChange.Played(item(MediaType.TRACK))
        assertEquals(listOf(Outdated.YES, Outdated.YES, Outdated.NO), listOf("recently_played", "in_progress", "random_artists").map { played.outdates(row(it), emptyList()) })
        assertEquals(Outdated.PERHAPS, LibraryChange.Updated(member(MediaType.PODCAST, "1")).outdates(row("latest_episodes"), emptyList()), "it was put back")
        assertEquals(Outdated.YES, LibraryChange.Unheard.outdates(row("random_artists"), emptyList()))
    }

    @Test fun whatOnlyPerhapsChangedIsAskedAboutLessAndLessWhileItGoesOn() = runTest {
        val changes = MutableSharedFlow<LibraryChange>()
        var reads = 0
        backgroundScope.launch { followLibrary(changes, MutableSharedFlow<Int>(), { if (it is LibraryChange.Updated) Outdated.PERHAPS else Outdated.YES }) { reads++ } }
        runCurrent()
        repeat(600) {
            changes.emit(LibraryChange.Updated(item(MediaType.ARTIST, "$it")))
            advanceTimeBy(1_000)
        }
        assertTrue(reads in 5..20, "$reads reads in ten minutes")
        val before = reads
        changes.emit(LibraryChange.Added(item(MediaType.ALBUM)))
        advanceTimeBy(2_100)
        assertTrue(reads > before, "what surely changed does not wait")
        advanceTimeBy(200_000)
        val quiet = reads
        changes.emit(LibraryChange.Updated(item(MediaType.ARTIST)))
        advanceTimeBy(1_100)
        assertEquals(quiet + 1, reads, "after a quiet while it is asked about at once")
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
        assertEquals(true, LibraryChange.Updated(item(MediaType.PODCAST)).changesPageOf(item(MediaType.PODCAST)), "it can have new episodes")
        assertEquals(false, LibraryChange.Updated(album).changesPageOf(album))
        assertEquals(true, LibraryChange.Unheard.changesPageOf(album))
    }
}
