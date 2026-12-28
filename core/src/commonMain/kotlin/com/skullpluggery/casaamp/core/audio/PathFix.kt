package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayingStream

private const val CONFIGURE_PLAYERS = "config.players.write"
private const val CONTROL_QUEUES = "queues.control"
private const val EVERY_SCOPE = "*"

/* What Music Assistant does to the audio because of a setting an app may change, with the scope it asks for. */
enum class ServerSetting(internal val scope: String) {
    NORMALISATION(CONFIGURE_PLAYERS),
    DSP(CONFIGURE_PLAYERS),
    CROSSFADE(CONTROL_QUEUES),
    SPEED(CONTROL_QUEUES),
    AMBIENT_SOUND(CONTROL_QUEUES),
}

sealed interface PathFix {
    /* `playerId` is the player that holds the setting, which in a group can be another than the selected one. */
    data class Server(val setting: ServerSetting, val playerId: String, val playerName: String, val allowed: Boolean) : PathFix

    data object MatchOutput : PathFix
}

/* The changes the user can undo from here. The others are the source's, or a choice or limit of the speaker's hardware,
   and a volume is never raised for the user. Without `scopes` it is not known what the account may do, so the server decides. */
fun pathFixesOf(
    reasons: List<NotBitPerfectReason>,
    playing: PlayingStream,
    players: List<Player>,
    scopes: Set<String>?,
    matchingHelps: Boolean,
): Map<NotBitPerfectReason, PathFix> = reasons.mapNotNull { reason ->
    val fix = when (reason) {
        is NotBitPerfectReason.OutputResampled -> PathFix.MatchOutput.takeIf { matchingHelps && matchedCodecAt(reason.to) == SpeakerCodec.PCM }
        is NotBitPerfectReason.OutputReducedDepth -> PathFix.MatchOutput.takeIf { matchingHelps }
        else -> settingOf(reason)?.let { setting ->
            holderOf(setting, playing, players)?.let { PathFix.Server(setting, it.playerId, it.name, allowed = mayChange(setting, scopes)) }
        }
    }
    fix?.let { reason to it }
}.toMap()

private fun settingOf(reason: NotBitPerfectReason): ServerSetting? = when (reason) {
    NotBitPerfectReason.Normalisation -> ServerSetting.NORMALISATION
    NotBitPerfectReason.Dsp -> ServerSetting.DSP
    NotBitPerfectReason.Crossfade -> ServerSetting.CROSSFADE
    is NotBitPerfectReason.PlaybackSpeed -> ServerSetting.SPEED
    NotBitPerfectReason.Overlay -> ServerSetting.AMBIENT_SOUND
    else -> null
}

private fun mayChange(setting: ServerSetting, scopes: Set<String>?) = scopes == null || EVERY_SCOPE in scopes || setting.scope in scopes

private fun holderOf(setting: ServerSetting, playing: PlayingStream, players: List<Player>): Player? {
    val player = { id: String -> players.firstOrNull { it.playerId == id } }
    if (setting != ServerSetting.DSP) return player(playing.queueId)
    val outputs = playing.details.audioProcessing?.outputs.orEmpty()
    val rendering = player(if (outputs.any { playing.speakerId in it.playerIds }) playing.speakerId else playing.leaderId)
    /* Before 2.11 a group player with a single member uses that member's DSP. */
    val onlyMember = rendering?.takeIf { it.type == "group" }?.let { (it.groupMembers - it.playerId).singleOrNull() }
    return onlyMember?.let(player) ?: rendering
}
