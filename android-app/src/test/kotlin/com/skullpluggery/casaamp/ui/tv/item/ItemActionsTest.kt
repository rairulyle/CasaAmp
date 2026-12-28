package com.skullpluggery.casaamp.ui.tv.item

import com.skullpluggery.casaamp.core.model.MediaItem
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
}
