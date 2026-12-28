package com.skullpluggery.casaamp.core.library

import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class EmptyItemsTest {
    private val podcast = MediaItem("7", "library", mediaType = MediaType.PODCAST)

    @Test fun aPodcastWithoutACountIsUnknownUntilItIsRead() {
        val none = EmptyItems("a")
        assertEquals(List(2) { Contents.UNKNOWN }, listOf(null, 0).map { none.contentsOf(podcast.copy(totalEpisodes = it)) })
        assertEquals(Contents.SOME, none.contentsOf(podcast.copy(totalEpisodes = 3)))
        assertEquals(Contents.NONE, none.read(ItemPlace(MediaType.PODCAST, "library", "7"), empty = true).contentsOf(podcast))
        assertEquals(Contents.SOME, none.read(ItemPlace(MediaType.PODCAST, "library", "7"), empty = false).contentsOf(podcast))
    }

    @Test fun anythingElseHoldsSomethingUnlessItWasFoundEmpty() {
        val playlist = MediaItem("7", "library", mediaType = MediaType.PLAYLIST)
        assertEquals(Contents.SOME, EmptyItems("a").contentsOf(playlist))
        assertEquals(Contents.NONE, EmptyItems("a").read(ItemPlace(MediaType.PLAYLIST, "library", "7"), empty = true).contentsOf(playlist))
    }

    @Test fun idsOfOneServerSayNothingAboutAnother() {
        val known = EmptyItems("a").read(ItemPlace(MediaType.PODCAST, "library", "7"), empty = true)
        assertEquals(Contents.NONE, known.of("a").contentsOf(podcast))
        assertEquals(Contents.UNKNOWN, known.of("b").contentsOf(podcast))
    }

    @Test fun whatIsOfferedIsNeverTakenBack() {
        assertEquals(Offer(Contents.SOME), Offer(Contents.SOME).then(Contents.NONE))
        val late = Offer(Contents.UNKNOWN).then(Contents.UNKNOWN).then(Contents.SOME)
        assertEquals(Offer(Contents.SOME, late = true), late)
        assertEquals(late, late.then(Contents.NONE))
    }
}
