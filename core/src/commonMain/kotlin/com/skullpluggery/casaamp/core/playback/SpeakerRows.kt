package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue

sealed interface SpeakerStatus {
    data class Playing(val title: String?) : SpeakerStatus
    data object Starting : SpeakerStatus
    data object Paused : SpeakerStatus
    data object Idle : SpeakerStatus
    data object Unavailable : SpeakerStatus
    /* This device, while its group plays and another app has the sound. */
    data object SilentHere : SpeakerStatus
    data class Grouped(val leaderName: String) : SpeakerStatus
}

data class SpeakerRow(
    val player: Player,
    val selected: Boolean,
    val followerCount: Int,
    val canReceiveQueue: Boolean,
    val status: SpeakerStatus,
    val isOwn: Boolean,
    /** Whether the speaker has something to play or pause; one that plays along leaves that to its leader. */
    val canPlayPause: Boolean = false,
    val isPlaying: Boolean = false,
    val showsStarting: Boolean = false,
    val stops: StopReach? = null,
)

internal fun statusOf(source: PlaybackSource): SpeakerStatus = when {
    !source.player.available -> SpeakerStatus.Unavailable
    source.playsAlong -> SpeakerStatus.Grouped(source.leader.name)
    source.showsStarting -> SpeakerStatus.Starting
    source.isPlaying -> SpeakerStatus.Playing(source.player.currentMedia?.title?.ifEmpty { null })
    source.state == PlaybackState.PAUSED -> SpeakerStatus.Paused
    else -> SpeakerStatus.Idle
}

internal fun speakerRows(
    listed: List<Player>,
    selected: Player?,
    all: List<Player>,
    queues: Map<String, PlayerQueue>,
    hasMusic: Boolean,
    ownId: String?,
): List<SpeakerRow> {
    return listed.map { player ->
        val source = sourceOf(player, all, queues)
        val isSelected = player.playerId == selected?.playerId
        val playsWithSelected = selected != null && source.leader.playerId == groupLeaderOf(selected, all).playerId
        SpeakerRow(
            player = player,
            selected = isSelected,
            followerCount = followersOf(player).size,
            canReceiveQueue = hasMusic && player.available && !playsWithSelected,
            status = statusOf(source),
            isOwn = player.playerId == ownId,
            canPlayPause = player.available && !source.playsAlong && source.title.isNotBlank(),
            isPlaying = source.isPlaying,
            showsStarting = source.showsStarting,
            stops = source.stops,
        )
    }
}
