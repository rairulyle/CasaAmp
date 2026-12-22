package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.players.PlayersRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val SET_MEMBERS = "set_members"

/* Music Assistant's PlayerCommandFailed. */
private const val PLAYER_COMMAND_FAILED = 11

private val confirmWait = 10.seconds

/** `FIXED` is a member that Music Assistant does not let leave. */
enum class Membership { OUT, JOINING, IN, LEAVING, FIXED }

data class GroupChoice(val player: Player, val membership: Membership, val status: SpeakerStatus, val isOwn: Boolean)

/** The speakers that play, or could play, together with `leader`: the selected speaker, or the one it plays along with. */
data class SpeakerGroup(val leader: Player, val choices: List<GroupChoice>)

internal data class GroupChange(val leaderId: String, val playerId: String)

/* A member of a group player also names the member that leads its sync; the group player is the one that manages the members. */
internal fun groupLeaderOf(player: Player, all: List<Player>): Player =
    listOfNotNull(player.activeGroup, player.syncedTo)
        .firstNotNullOfOrNull { id -> all.firstOrNull { it.playerId == id } }
        ?: player

internal fun followersOf(player: Player): List<String> = player.groupMembers - player.playerId

private fun isOthersPrivate(player: Player, ownId: String?) = player.private && player.playerId != ownId

private fun canJoin(leader: Player, player: Player): Boolean =
    player.available && player.playerId != leader.playerId &&
        (player.playerId in leader.canGroupWith || player.provider in leader.canGroupWith)

/* A private player belongs to one device, which alone may group it. Hidden players are not offered either, but one
   that already plays along is shown so that it can be taken out. */
internal fun speakerGroupOf(
    selected: Player,
    listed: List<Player>,
    all: List<Player>,
    ownId: String?,
    changes: Map<GroupChange, Boolean>,
): SpeakerGroup? {
    val leader = groupLeaderOf(selected, all)
    if (!leader.available || isOthersPrivate(leader, ownId) || SET_MEMBERS !in leader.supportedFeatures) return null
    val followers = followersOf(leader)
    val listedIds = listed.map { it.playerId }.toSet()
    val choices = (listed + all.filter { it.playerId !in listedIds && it.playerId in followers }).mapNotNull { player ->
        val joining = changes[GroupChange(leader.playerId, player.playerId)]
        val offered = canJoin(leader, player) && !isOthersPrivate(player, ownId)
        val membership = when {
            joining != null -> if (joining) Membership.JOINING else Membership.LEAVING
            player.playerId in followers -> if (player.playerId in leader.staticGroupMembers) Membership.FIXED else Membership.IN
            offered -> Membership.OUT
            else -> return@mapNotNull null
        }
        GroupChoice(player, membership, statusOf(player, all), isOwn = player.playerId == ownId)
    }
    return SpeakerGroup(leader, choices).takeIf { choices.isNotEmpty() }
}

/* The server leaves out a speaker that cannot join without failing the command, and speakers report their group a
   while after the reply, so a change counts as made only once the leader's members show it. */
internal class Grouping(private val players: PlayersRepository) {
    private val _changes = MutableStateFlow<Map<GroupChange, Boolean>>(emptyMap())
    val changes: StateFlow<Map<GroupChange, Boolean>> = _changes.asStateFlow()

    suspend fun change(leaderId: String, playerId: String, join: Boolean) {
        val change = GroupChange(leaderId, playerId)
        if (change in _changes.getAndUpdate { if (change in it) it else it + (change to join) }) return
        try {
            val ids = listOf(playerId)
            players.setMembers(leaderId, add = if (join) ids else emptyList(), remove = if (join) emptyList() else ids)
            withTimeoutOrNull(confirmWait) {
                players.players.first { all ->
                    all.any { it.playerId == leaderId && playerId in followersOf(it) } == join
                }
            } ?: throw MaException(PLAYER_COMMAND_FAILED, "group change not confirmed")
        } finally {
            _changes.update { it - change }
        }
    }
}
