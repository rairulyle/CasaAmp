package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.NoReplyException
import com.skullpluggery.casaamp.core.api.NotConnectedException
import com.skullpluggery.casaamp.core.api.PLAYER_COMMAND_FAILED
import com.skullpluggery.casaamp.core.api.attempt
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val SET_MEMBERS = "set_members"
private const val GROUP_PLAYER = "group"

private val confirmWait = 10.seconds

/** `FIXED` is a member that Music Assistant does not let leave. */
enum class Membership { OUT, JOINING, IN, LEAVING, FIXED }

data class GroupChoice(val player: Player, val membership: Membership, val status: SpeakerStatus, val isOwn: Boolean)

/** The speakers that play, or could play, together with `leader`: the selected speaker, or the one it plays along with. */
data class SpeakerGroup(
    val leader: Player,
    val choices: List<GroupChoice>,
    /** Null while the leader plays alone. */
    val volume: Int? = null,
)

internal data class GroupChange(val leaderId: String, val playerId: String)

/* A member of a group player also names the member that leads its sync; the group player is the one that manages the members. */
internal fun groupLeaderOf(player: Player, all: List<Player>): Player =
    listOfNotNull(player.activeGroup, player.syncedTo)
        .firstNotNullOfOrNull { id -> all.firstOrNull { it.playerId == id } }
        ?: player

internal fun followersOf(player: Player): List<String> = player.groupMembers - player.playerId

/* A group player makes no sound of its own. */
internal fun membersOf(leader: Player): List<String> =
    if (leader.type == GROUP_PLAYER) followersOf(leader) else leader.groupMembers + leader.playerId

internal fun playsWithOthers(playerId: String?, all: List<Player>): Boolean {
    val player = all.firstOrNull { it.playerId == playerId } ?: return false
    val members = membersOf(groupLeaderOf(player, all))
    return all.any { it.playerId in members && it.playerId != playerId && it.available }
}

/* Surely alone: known to the server, and together with no speaker, not even one that is away or that this user may not be
   shown. So it is more than `playsWithOthers` being false, and what has to stay in time asks this. */
internal fun playsAlone(playerId: String?, all: List<Player>): Boolean =
    playerId != null && all.any { it.playerId == playerId } && !isTogether(playerId, all)

/* The id of the group or the speaker it plays along with, which this user may not be shown. */
internal fun followedBy(player: Player): String? = listOf(player.activeGroup, player.syncedTo).firstOrNull { !it.isNullOrEmpty() && it != player.playerId }

/* Also with a speaker that is away: it would play along again once it is back. */
internal fun isTogether(playerId: String, all: List<Player>): Boolean {
    val player = all.firstOrNull { it.playerId == playerId } ?: return false
    return followedBy(player) != null || followersOf(player).isNotEmpty()
}

internal fun playTogether(playerId: String?, otherId: String?, all: List<Player>): Boolean {
    val leaders = listOf(playerId, otherId).map { id -> all.firstOrNull { it.playerId == id }?.let { groupLeaderOf(it, all).playerId } }
    return leaders[0] != null && leaders[0] == leaders[1]
}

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
    queues: Map<String, PlayerQueue>,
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
        GroupChoice(player, membership, statusOf(sourceOf(player, all, queues)), isOwn = player.playerId == ownId)
    }
    return SpeakerGroup(leader, choices, groupVolumeOf(leader, all)).takeIf { choices.isNotEmpty() }
}

/* As the server counts it, the loudest member, but from the levels the speakers' rows show: its own `group_volume` has
   what was just asked of a speaker only once the speaker reports it. */
private fun groupVolumeOf(leader: Player, all: List<Player>): Int? =
    if (followersOf(leader).isEmpty()) null else volumeMembersOf(leader, all).maxOfOrNull { it.volumeLevel ?: 0 }

/* The server leaves out a speaker that cannot join without failing the command, and speakers report their group a
   while after the reply, or before a slow one, so a change counts as made only once the leader's members show it.
   A change is pending for at most the client's call timeout and `confirmWait` together. */
internal class Grouping(private val players: PlayersRepository, private val session: MaSession) {
    private val _changes = MutableStateFlow<Map<GroupChange, Boolean>>(emptyMap())
    val changes: StateFlow<Map<GroupChange, Boolean>> = _changes.asStateFlow()
    private val clearing = Mutex()

    suspend fun change(leaderId: String, playerId: String, join: Boolean) {
        val change = GroupChange(leaderId, playerId)
        if (change in _changes.getAndUpdate { if (change in it) it else it + (change to join) }) return
        val connection = connectionOf(session.state.value)
        try {
            merge(shown(change, join), requested(change, join), ended(connection)).first()
        } catch (_: NoReplyException) {
            throw MaException(PLAYER_COMMAND_FAILED, "no reply to the group change")
        } catch (e: NotConnectedException) {
            if (connectionOf(session.state.value) == connection) throw e
        } finally {
            _changes.update { it - change }
        }
    }

    /* The server sends a member's clear on to its leader, so the timer goes only while the speaker plays alone: it
       leaves the group for a moment, and joining clears the timer. Not to be cut off in between. */
    suspend fun clearFollowersSleepTimer(leaderId: String, playerId: String) {
        if (!clearing.tryLock()) return
        try {
            withContext(NonCancellable) {
                try {
                    change(leaderId, playerId, join = false)
                    withTimeoutOrNull(confirmWait) { players.players.first { all -> all.any { it.playerId == playerId && it.playsAlone(all) } } }
                } finally {
                    change(leaderId, playerId, join = true)
                }
            }
        } finally {
            clearing.unlock()
        }
    }

    /* Else the speaker's timer would stop the whole group. One the server keeps shows as the group's. */
    private suspend fun clearSleepTimer(playerId: String) {
        val all = players.players.value
        val player = all.firstOrNull { it.playerId == playerId } ?: return
        if (!player.hasSleepTimer || !player.playsAlone(all)) return
        attempt { players.setSleepTimer(playerId, SleepTimer.Off) }
    }

    private fun Player.playsAlone(all: List<Player>) = groupLeaderOf(this, all).playerId == playerId

    /* With another connection, or none, the row shows what the server says next, and the next session must not hear
       of this one's change. */
    private fun ended(connection: Int?): Flow<Unit> = session.state.filter { connectionOf(it) != connection }.map {}

    private fun connectionOf(state: SessionState): Int? = (state as? SessionState.Ready)?.seq

    private fun shown(change: GroupChange, join: Boolean): Flow<Unit> = players.players
        .filter { all -> all.any { it.playerId == change.leaderId && change.playerId in followersOf(it) } == join }
        .map {}

    private fun requested(change: GroupChange, join: Boolean): Flow<Unit> = flow {
        if (join) clearSleepTimer(change.playerId)
        val ids = listOf(change.playerId)
        players.setMembers(change.leaderId, add = if (join) ids else emptyList(), remove = if (join) emptyList() else ids)
        delay(confirmWait)
        throw MaException(PLAYER_COMMAND_FAILED, "group change not confirmed")
    }
}
