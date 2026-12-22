package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.Player

sealed interface SpeakerStatus {
    data class Playing(val title: String?) : SpeakerStatus
    data object Paused : SpeakerStatus
    data object Idle : SpeakerStatus
    data object Unavailable : SpeakerStatus
    data class Grouped(val leaderName: String) : SpeakerStatus
}

data class SpeakerRow(
    val player: Player,
    val selected: Boolean,
    val followerCount: Int,
    val grouped: Boolean,
    val canGroup: Boolean,
    val canReceiveQueue: Boolean,
    val status: SpeakerStatus,
    val isOwn: Boolean,
)

internal fun leaderOf(player: Player, all: List<Player>): Player {
    val leaderId = player.syncedTo ?: player.activeGroup ?: return player
    return all.firstOrNull { it.playerId == leaderId } ?: player
}

internal fun canJoin(target: Player?, candidate: Player?): Boolean {
    if (target == null || candidate == null || !candidate.available || candidate.playerId == target.playerId) return false
    return candidate.playerId in target.canGroupWith || candidate.provider in target.canGroupWith
}

internal fun isMemberOf(target: Player?, playerId: String): Boolean =
    target != null && playerId != target.playerId && playerId in target.groupMembers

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
    val target = selected?.let { leaderOf(it, all) }
    return listed.map { player ->
        val isSelected = player.playerId == selected?.playerId
        SpeakerRow(
            player = player,
            selected = isSelected,
            followerCount = followersOf(player).size,
            grouped = isMemberOf(target, player.playerId),
            canGroup = canJoin(target, player),
            canReceiveQueue = hasMusic && player.available && !isSelected,
            status = statusOf(player, all),
            isOwn = player.playerId == ownId,
        )
    }
}
