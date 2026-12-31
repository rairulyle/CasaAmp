package com.skullpluggery.casaamp.core.playback

import com.skullpluggery.casaamp.core.model.Player
import kotlin.math.roundToInt

private const val NO_CONTROL = "none"
private const val LOUDEST = 100

enum class VolumeKey { UP, DOWN, MUTE }

/** The speaker, or the group under its leader, whose volume the volume keys change while the app is open. */
data class VolumeTarget(
    val playerId: String,
    val name: String,
    /** How many speakers play along. */
    val followers: Int,
    val grouped: Boolean,
    val level: Int,
    val muted: Boolean,
    val canMute: Boolean,
)

sealed interface VolumeChange {
    data class Step(val up: Boolean) : VolumeChange
    data class Mute(val muted: Boolean) : VolumeChange
}

/* One that is switched off makes no sound, and from 2.11 the server ignores its volume. */
internal fun takesVolume(player: Player): Boolean =
    player.available && player.powered != false && player.volumeControl != NO_CONTROL && player.volumeLevel != null

private fun takesMute(player: Player): Boolean = player.available && player.powered != false && player.muteControl != NO_CONTROL

/* The speakers a change of the group's volume moves. */
internal fun volumeMembersOf(leader: Player, all: List<Player>): List<Player> {
    val members = membersOf(leader)
    return all.filter { it.playerId in members && takesVolume(it) }
}

/* Null where the system is to handle the volume keys. That is so too for this device while it plays alone: its volume in
   Music Assistant only turns down what the app sends to the system, whose own volume is the one that makes it louder. */
internal fun volumeTargetOf(selected: Player?, ownId: String?, all: List<Player>): VolumeTarget? {
    val player = all.firstOrNull { it.playerId == selected?.playerId }?.takeIf { it.available } ?: return null
    val leader = groupLeaderOf(player, all)
    val grouped = playsWithOthers(player.playerId, all)
    if (!leader.available || (!grouped && player.playerId == ownId)) return null
    val speakers = if (grouped) volumeMembersOf(leader, all) else listOf(player).filter(::takesVolume)
    val mutable = if (grouped) all.filter { it.playerId in membersOf(leader) && takesMute(it) } else speakers.filter(::takesMute)
    return VolumeTarget(
        playerId = if (grouped) leader.playerId else player.playerId,
        name = if (grouped) leader.name else player.name,
        followers = if (grouped) followersOf(leader).size else 0,
        grouped = grouped,
        level = speakers.maxOfOrNull { it.volumeLevel ?: 0 } ?: return null,
        muted = mutable.isNotEmpty() && mutable.all { it.volumeMuted == true },
        canMute = mutable.isNotEmpty(),
    )
}

/** Whether now playing shows the volume beside the speaker's name. It is the only sign of the volume then: whatever else would
    tell of a change asks this first, by [VolumeKeys.inLine]. Without the last three it is whether opening the player leads to it. */
fun lineShowsVolume(wanted: Boolean, hasTrack: Boolean, hasRoom: Boolean, playerOpen: Boolean = true, covered: Boolean = false, controlsShown: Boolean = true): Boolean =
    wanted && hasTrack && hasRoom && playerOpen && !covered && controlsShown

/** Null where the key is the system's. The server keeps a muted speaker muted whatever its level, so louder unmutes it first. */
fun volumeChangeOf(key: VolumeKey, target: VolumeTarget?): VolumeChange? = when {
    target == null -> null
    key == VolumeKey.MUTE -> VolumeChange.Mute(!target.muted).takeIf { target.canMute }
    key == VolumeKey.UP && target.muted && target.canMute -> VolumeChange.Mute(false)
    else -> VolumeChange.Step(up = key == VolumeKey.UP)
}

/* The step the server takes unless a fixed one is set there. */
private fun volumeStepAt(level: Int): Int = when (level) {
    in 0..9, in 91..100 -> 1
    in 10..29, in 71..90 -> 2
    else -> 3
}

/* A group moves only by the server's steps, which keep the balance between its members: how many of them come closest to `by`
   without passing it, but always one. */
internal fun stepsFor(level: Int, by: Int): Int {
    val up = by > 0
    val wanted = (level + by).coerceIn(0, LOUDEST)
    return generateSequence(level) { at -> (at + if (up) volumeStepAt(at) else -volumeStepAt(at)).coerceIn(0, LOUDEST).takeIf { it != at } }
        .drop(1)
        .takeWhile { if (up) it <= wanted else it >= wanted }
        .count()
        .coerceAtLeast(1)
}

/* As the server moves them: the loudest by a step, each other one by the same part of its way to the end. */
internal fun levelsAfterStep(speakers: List<Player>, up: Boolean): Map<String, Int> {
    val loudest = speakers.maxOfOrNull { it.volumeLevel ?: 0 } ?: return emptyMap()
    val target = (loudest + if (up) volumeStepAt(loudest) else -volumeStepAt(loudest)).coerceIn(0, LOUDEST)
    return speakers.associate { speaker ->
        val level = speaker.volumeLevel ?: 0
        speaker.playerId to when {
            target == loudest -> level
            up -> level + ((LOUDEST - level) * (target - loudest) / (LOUDEST - loudest).toDouble()).roundToInt()
            else -> (level * target / loudest.toDouble()).roundToInt()
        }
    }
}
