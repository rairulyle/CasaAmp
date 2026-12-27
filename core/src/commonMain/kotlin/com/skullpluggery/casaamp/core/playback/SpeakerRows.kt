package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player

sealed interface SpeakerStatus {
    data class Playing(val title: String?) : SpeakerStatus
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
)

internal fun statusOf(player: Player, all: List<Player>): SpeakerStatus {
    val leaderName = groupLeaderOf(player, all).takeIf { it.playerId != player.playerId }?.name
    return when {
        !player.available -> SpeakerStatus.Unavailable
        leaderName != null -> SpeakerStatus.Grouped(leaderName)
        player.playbackState == PlaybackState.PLAYING ->
            SpeakerStatus.Playing(player.currentMedia?.title?.takeIf { it.isNotEmpty() })
        player.playbackState == PlaybackState.PAUSED -> SpeakerStatus.Paused
        else -> SpeakerStatus.Idle
    }
}

internal fun speakerRows(
    listed: List<Player>,
    selected: Player?,
    all: List<Player>,
    hasMusic: Boolean,
    ownId: String?,
): List<SpeakerRow> {
    return listed.map { player ->
        val isSelected = player.playerId == selected?.playerId
        val playsWithSelected = selected != null && groupLeaderOf(player, all).playerId == groupLeaderOf(selected, all).playerId
        SpeakerRow(
            player = player,
            selected = isSelected,
            followerCount = followersOf(player).size,
            canReceiveQueue = hasMusic && player.available && !playsWithSelected,
            status = statusOf(player, all),
            isOwn = player.playerId == ownId,
        )
    }
}
