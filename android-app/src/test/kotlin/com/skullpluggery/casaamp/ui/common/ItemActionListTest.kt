package com.skullpluggery.casaamp.ui.common

import com.skullpluggery.casaamp.R
import com.skullpluggery.casaamp.core.library.Contents
import com.skullpluggery.casaamp.core.library.KnownLikes
import com.skullpluggery.casaamp.core.library.Offer
import com.skullpluggery.casaamp.core.library.PlayedMark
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

    private fun labels(item: MediaItem, likes: KnownLikes = KnownLikes(), actions: MediaActions = this.actions, offersDislike: Boolean = false, offer: Offer = Offer(Contents.SOME)) =
        actionsFor(item, likes, offer, actions, offersDislike = offersDislike).map { it.label }

    @Test fun aTracksRowHasNoDislike() {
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
            labels(track, KnownLikes(canDislike = true)),
        )
    }

    @Test fun aTracksOwnPageIsNotOfferedThere() {
        val track = item(MediaType.TRACK)
        assertEquals(1, labels(track).count { it == R.string.action_go_to_track })
        val onItsPage = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, page = track)
        assertEquals(0, labels(track, actions = onItsPage).count { it == R.string.action_go_to_track })
        assertEquals(0, labels(track.copy(provider = "external")).count { it == R.string.action_go_to_track })
    }

    @Test fun anAlbumShufflesAndAPlaylistHasNoMix() {
        val shared = listOf(R.string.action_play_next, R.string.action_add_to_queue, R.string.action_shuffle)
        assertEquals(shared + R.string.action_endless_mix + R.string.action_liked, labels(item(MediaType.ALBUM).copy(favorite = true)))
        assertEquals(shared + R.string.action_like, labels(item(MediaType.PLAYLIST)))
    }

    @Test fun whatIsSpokenIsNeverShuffledAndOnlyAnEpisodeLeadsToItsPodcast() {
        val queues = listOf(R.string.action_play_next, R.string.action_add_to_queue)
        assertEquals(queues + R.string.action_like, labels(item(MediaType.AUDIOBOOK)))
        assertEquals(queues + R.string.action_like, labels(item(MediaType.PODCAST)))
        val podcast = item(MediaType.PODCAST)
        val episode = item(MediaType.PODCAST_EPISODE).copy(podcast = podcast)
        assertEquals(queues + R.string.action_go_to_podcast, labels(episode))
        val onItsPage = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, page = podcast)
        assertEquals(queues, labels(episode, actions = onItsPage))
    }

    @Test fun whatHoldsNothingOffersNothingThatPlays() {
        val writes = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, writeTag = {})
        listOf(MediaType.PODCAST, MediaType.PLAYLIST, MediaType.ALBUM).map(::item).forEach { item ->
            listOf(Contents.NONE, Contents.UNKNOWN).forEach { assertEquals(listOf(R.string.action_like), labels(item, actions = writes, offer = Offer(it))) }
            assertEquals(emptyList(), playActions(item, playable = false, {}, {}, {}))
        }
    }

    @Test fun whatIsFoundToPlayLaterMovesNothingThatShowed() {
        val podcast = item(MediaType.PODCAST)
        val before = Offer(Contents.UNKNOWN)
        val shown = labels(podcast, KnownLikes(canDislike = true), offersDislike = true, offer = before)
        val after = labels(podcast, KnownLikes(canDislike = true), offersDislike = true, offer = before.then(Contents.SOME))
        assertEquals(shown + R.string.action_play_next + R.string.action_add_to_queue, after)
    }

    @Test fun anEpisodeIsMarkedInItsMenuAndOnItsPageAlike() {
        val episode = item(MediaType.PODCAST_EPISODE)
        val marks = mutableListOf<PlayedMark>()
        val marking = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, mark = { _, mark -> marks += mark })
        val offered = actionsFor(episode, KnownLikes(), Offer(Contents.SOME), marking, standing = ItemStanding(marks = PlayedMark.entries))
        assertEquals(listOf(R.string.action_mark_played, R.string.action_mark_unplayed), offered.map { it.label }.takeLast(2))
        offered.takeLast(2).forEach { it.onClick() }
        assertEquals(PlayedMark.entries, marks.toList())
    }

    @Test fun theLibraryTakesAnItemInAtOnceAndAsksBeforeItLetsGo() {
        val changed = mutableListOf<String>()
        val keeping = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, addToLibrary = { changed += "in" }, removeFromLibrary = { changed += "out" })
        fun offered(type: MediaType, inLibrary: Boolean?) = standingActions(item(type), ItemStanding(inLibrary = inLibrary), keeping).singleOrNull()
        assertEquals(null, offered(MediaType.PODCAST_EPISODE, null))
        assertEquals(R.string.action_add_to_library to null, offered(MediaType.ALBUM, false)?.let { it.label to it.confirm })
        assertEquals(R.string.action_remove_from_library to R.string.library_remove_confirm_tracks, offered(MediaType.ALBUM, true)?.let { it.label to it.confirm })
        assertEquals(R.string.library_remove_confirm_albums, offered(MediaType.ARTIST, true)?.confirm)
        assertEquals(R.string.library_remove_confirm, offered(MediaType.RADIO, true)?.confirm)
        listOf(false, true).forEach { offered(MediaType.TRACK, it)?.onClick?.invoke() }
        assertEquals(listOf("in", "out"), changed.toList())
    }

    @Test fun aStationCanOnlyBeLiked() = assertEquals(listOf(R.string.action_like), labels(item(MediaType.RADIO)))

    @Test fun aCardOffersADislikeWhereTheServerKeepsThem() {
        val station = item(MediaType.RADIO)
        val likes = KnownLikes(canDislike = true)
        assertEquals(listOf(R.string.action_like, R.string.action_dislike), labels(station, likes, offersDislike = true))
        assertEquals(listOf(R.string.action_like, R.string.action_remove_dislike), labels(station.copy(favorite = false), likes, offersDislike = true))
        assertEquals(listOf(R.string.action_like), labels(station.copy(favorite = false), offersDislike = true))
    }

    @Test fun eachActsOnTheItem() {
        actionsFor(item(MediaType.ALBUM), KnownLikes(canDislike = true), Offer(Contents.SOME), actions, offersDislike = true).forEach { it.onClick() }
        assertEquals(listOf("next 1", "queue 1", "shuffle 1", "mix 1", "like 1", "dislike 1"), done)
    }

    @Test fun onlyAlbumsAndPlaylistsGoOnATagAndOnlyWhereOneCanBeWritten() {
        val written = mutableListOf<String>()
        val writing = MediaActions({}, {}, {}, {}, {}, {}, {}, {}, actions.playlists, writeTag = { written += it.uri })
        fun of(type: MediaType, name: String) = MediaItem(itemId = "1", provider = "library", name = "One", uri = "library://$name/1", mediaType = type)
        val album = of(MediaType.ALBUM, "album")
        fun offers(item: MediaItem, actions: MediaActions) = R.string.action_write_tag in labels(item, actions = actions)
        assertEquals(listOf(true, true), listOf(album, of(MediaType.PLAYLIST, "playlist")).map { offers(it, writing) })
        assertEquals(listOf(false, false), listOf(of(MediaType.ARTIST, "artist"), of(MediaType.TRACK, "track")).map { offers(it, writing) })
        assertEquals(false, offers(album, actions))
        actionsFor(album, KnownLikes(), Offer(Contents.SOME), writing).single { it.label == R.string.action_write_tag }.onClick()
        assertEquals(listOf("library://album/1"), written)
    }
}
