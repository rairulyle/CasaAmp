package com.skullpluggery.casaamp.ui.tv.item

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.PlayedMark
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import com.skullpluggery.casaamp.ui.common.ItemStanding
import com.skullpluggery.casaamp.ui.common.PlayBlock
import com.skullpluggery.casaamp.ui.common.PlaylistChoice
import com.skullpluggery.casaamp.ui.common.MediaActions
import kotlin.test.Test
import kotlin.test.assertEquals

class ItemActionsTest {
    private var now = 10_000L
    private val done = mutableListOf<String>()
    private val actions = ItemActions(
        play = { done += "play" },
        shuffle = { done += "shuffle" },
        playNext = { done += "next" },
        addToQueue = { done += "queue" },
        startMix = { done += "mix" },
        playTrack = {},
        playChapter = {},
        openPage = { done += "open" },
        toggleLike = {},
        sort = { _, _ -> },
        showSource = {},
        retry = {},
        track = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, PlaylistChoice({ null }) { _, _ -> }),
    )

    @Test fun aPageJustOpenedIgnoresOnlyItsPlayButtons() {
        val held = actions.heldBy(PlayBlock { now }.apply { start() })
        val pressAll = {
            held.play()
            held.shuffle()
            held.playNext()
            held.addToQueue()
            held.startMix()
        }
        pressAll()
        now += 499
        pressAll()
        assertEquals(emptyList(), done)
        held.openPage(MediaItem(itemId = "a", name = "The Example Band"))
        assertEquals(listOf("open"), done)
        now += 1
        pressAll()
        assertEquals(listOf("open", "play", "shuffle", "next", "queue", "mix"), done)
    }

    private fun labels(type: MediaType, playable: Boolean = true) =
        headerActions(MediaItem(itemId = "1", provider = "library", mediaType = type), playable, actions).run { inRow.map { it.label } to inMenu.map { it.label } }

    @Test fun besidePlayAndTheLikeAPageHasShuffleAndKeepsTheRestInItsMenu() {
        val queueing = listOf(R.string.action_play_next, R.string.action_add_to_queue)
        assertEquals(listOf(R.string.action_shuffle) to queueing, labels(MediaType.PLAYLIST))
        listOf(MediaType.ALBUM, MediaType.ARTIST).forEach {
            assertEquals(listOf(R.string.action_shuffle) to queueing + R.string.action_endless_mix, labels(it), "$it")
        }
        assertEquals(emptyList<Int>() to queueing + R.string.action_endless_mix, labels(MediaType.TRACK))
        listOf(MediaType.AUDIOBOOK, MediaType.PODCAST).forEach { assertEquals(emptyList<Int>() to queueing, labels(it), "$it") }
    }

    @Test fun aBookIsMarkedInItsPagesMenu() {
        val book = MediaItem(itemId = "1", provider = "library", mediaType = MediaType.AUDIOBOOK)
        assertEquals(R.string.action_mark_unplayed, headerActions(book, playable = true, actions, ItemStanding(marks = listOf(PlayedMark.UNPLAYED))).inMenu.last().label)
    }

    @Test fun aPageWithNothingToPlayOffersNeither() = assertEquals(emptyList<Int>() to emptyList(), labels(MediaType.ALBUM, playable = false))
}
