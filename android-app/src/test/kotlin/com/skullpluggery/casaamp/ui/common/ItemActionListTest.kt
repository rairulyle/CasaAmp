package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.model.MediaItem
import com.skullpluggery.casaamp.core.model.MediaType
import kotlin.test.Test
import kotlin.test.assertEquals

class ItemActionListTest {
    private val done = mutableListOf<String>()

    private fun does(what: String): (MediaItem) -> Unit = { done += "$what ${it.itemId}" }

    private val actions = MediaActions(
        playNext = does("next"),
        addToQueue = does("queue"),
        shuffle = does("shuffle"),
        startMix = does("mix"),
        openPage = does("open"),
        toggleLike = does("like"),
        toggleDislike = does("dislike"),
        refreshLike = {},
        playlists = PlaylistChoice({ null }) { _, _ -> },
    )

    private fun item(type: MediaType) = MediaItem(itemId = "1", provider = "library", uri = "library://${type.name.lowercase()}/1", mediaType = type)

    private fun labels(item: MediaItem, likes: KnownLikes = KnownLikes()) = actionsFor(item, likes, actions).map { it.label }

    @Test fun aTrackOffersWhatItsRowDoes() {
        val track = item(MediaType.TRACK).copy(album = item(MediaType.ALBUM), artists = listOf(item(MediaType.ARTIST)))
        assertEquals(
            listOf(
                R.string.action_play_next,
                R.string.action_add_to_queue,
                R.string.action_go_to_album,
                R.string.action_go_to_artist,
                R.string.action_go_to_track,
                R.string.action_endless_mix,
                R.string.action_like,
                R.string.action_add_to_playlist,
            ),
            labels(track),
        )
    }

    @Test fun anAlbumShufflesAndAPlaylistHasNoMix() {
        val shared = listOf(R.string.action_play_next, R.string.action_add_to_queue, R.string.action_shuffle)
        assertEquals(shared + R.string.action_endless_mix + R.string.action_liked, labels(item(MediaType.ALBUM).copy(favorite = true)))
        assertEquals(shared + R.string.action_like, labels(item(MediaType.PLAYLIST)))
    }

    @Test fun aStationCanOnlyBeLiked() = assertEquals(listOf(R.string.action_like), labels(item(MediaType.RADIO)))

    @Test fun aDislikeIsOfferedWhereTheServerKeepsThem() {
        val station = item(MediaType.RADIO)
        val likes = KnownLikes(canDislike = true)
        assertEquals(listOf(R.string.action_like, R.string.action_dislike), labels(station, likes))
        assertEquals(listOf(R.string.action_like, R.string.action_remove_dislike), labels(station.copy(favorite = false), likes))
        assertEquals(listOf(R.string.action_like), labels(station.copy(favorite = false)))
    }

    @Test fun eachActsOnTheItem() {
        actionsFor(item(MediaType.ALBUM), KnownLikes(canDislike = true), actions).forEach { it.onClick() }
        assertEquals(listOf("next 1", "queue 1", "shuffle 1", "mix 1", "like 1", "dislike 1"), done)
    }
}
