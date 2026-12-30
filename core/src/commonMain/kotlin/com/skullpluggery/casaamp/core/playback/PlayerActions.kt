package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.MediaType

/* What a player keeps on its surface, besides the like, which has its own state. */
enum class PlayerAction { PREVIOUS, SKIP_BACK, PLAY_PAUSE, SKIP_FORWARD, NEXT }

/* What it keeps one step away, the most used first. */
enum class MoreAction { SPEAKER, QUEUE, SHUFFLE, REPEAT, SPEED, STOP, SLEEP_TIMER, ADD_TO_PLAYLIST, LYRICS, AUDIO_PATH, PARTY, LOOK }

val NowPlaying.transportActions: List<PlayerAction>
    get() = PlayerAction.entries.filter {
        when (it) {
            PlayerAction.PREVIOUS, PlayerAction.NEXT -> canSkip
            PlayerAction.SKIP_BACK, PlayerAction.SKIP_FORWARD -> skipsSeconds
            PlayerAction.PLAY_PAUSE -> true
        }
    }

/* `lyricsUseful` is whether turning the lyrics on or off would change anything, `streamKnown` whether what comes out is
   known although no queue plays it, `lookOffered` whether the looks are not a touch away, as they are for a finger that can
   hold the artwork. */
fun moreActions(playing: NowPlaying?, lyricsUseful: Boolean, timerOffered: Boolean, streamKnown: Boolean, partyOffered: Boolean, lookOffered: Boolean): List<MoreAction> {
    val track = playing?.takeIf { it.hasTrack }
    return MoreAction.entries.filter {
        when (it) {
            MoreAction.SPEAKER -> true
            MoreAction.QUEUE -> track == null || track.hasQueue
            MoreAction.SHUFFLE, MoreAction.REPEAT -> track?.canReorder == true
            MoreAction.SPEED -> track?.hasSpeed == true
            MoreAction.STOP -> playing?.stops != null
            MoreAction.SLEEP_TIMER -> timerOffered
            MoreAction.ADD_TO_PLAYLIST -> track?.playingItem?.mediaType == MediaType.TRACK
            MoreAction.LYRICS -> track?.canHaveLyrics == true && lyricsUseful
            MoreAction.AUDIO_PATH -> track != null && (track.hasQueue || streamKnown)
            MoreAction.PARTY -> partyOffered
            MoreAction.LOOK -> track != null && lookOffered
        }
    }
}
