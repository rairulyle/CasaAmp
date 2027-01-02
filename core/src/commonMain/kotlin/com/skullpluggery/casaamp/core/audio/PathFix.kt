package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayingStream
import com.skullpluggery.casaamp.core.session.CONFIGURE_PLAYERS
import com.skullpluggery.casaamp.core.session.CONTROL_QUEUES
import com.skullpluggery.casaamp.core.session.grants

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

    data object HighSampleRates : PathFix

    data object StreamFormat : PathFix
}

/* The changes the user can undo from here. The others are the source's, or a choice or limit of the speaker's hardware,
   and a volume is never raised for the user. Without `scopes` it is not known what the account may do, so the server decides. */
fun pathFixesOf(
    reasons: List<NotBitPerfectReason>,
    playing: PlayingStream,
    players: List<Player>,
    scopes: Set<String>?,
    matchingHelps: Boolean,
    ratesLeftOut: List<Int> = emptyList(),
): Map<NotBitPerfectReason, PathFix> = reasons.mapNotNull { reason ->
    val fix = when (reason) {
        is NotBitPerfectReason.Resampled -> PathFix.HighSampleRates.takeIf { reason.from in ratesLeftOut && playing.speakerId == playing.leaderId }
        is NotBitPerfectReason.OutputResampled -> PathFix.MatchOutput.takeIf { matchingHelps && matchedCodecAt(reason.to) == SpeakerCodec.PCM }
        is NotBitPerfectReason.OutputReducedDepth -> PathFix.MatchOutput.takeIf { matchingHelps }
        else -> settingOf(reason)?.let { setting ->
            holderOf(setting, playing, players)?.let { PathFix.Server(setting, it.playerId, it.name, allowed = grants(scopes, setting.scope)) }
        }
    }
    fix?.let { reason to it }
}.toMap()

/* The rates this device's output takes and is not sent, as long as `highRates` is off. Another codec than the one that was
   asked for is a format the server chose itself, which the setting does not change. */
fun ratesLeftOut(playing: PlayingStream, local: LocalStage?, highRates: Boolean): List<Int> {
    val asked = local?.asked
    if (highRates || asked == null || asked.codec == SpeakerCodec.OPUS) return emptyList()
    val sent = outputFor(playing.details.audioProcessing, playing.speakerId, playing.leaderId, local)?.outputFormat
    val isAsAsked = sent == null || if (asked.codec == SpeakerCodec.PCM) sent.isPcm else sent.codec == asked.codec.name.lowercase()
    return if (isAsAsked) hiResRatesOf(local.output?.mixerFormats.orEmpty()) else emptyList()
}

private fun settingOf(reason: NotBitPerfectReason): ServerSetting? = when (reason) {
    NotBitPerfectReason.Normalisation -> ServerSetting.NORMALISATION
    NotBitPerfectReason.Dsp -> ServerSetting.DSP
    NotBitPerfectReason.Crossfade -> ServerSetting.CROSSFADE
    is NotBitPerfectReason.PlaybackSpeed -> ServerSetting.SPEED
    NotBitPerfectReason.Overlay -> ServerSetting.AMBIENT_SOUND
    else -> null
}

private fun holderOf(setting: ServerSetting, playing: PlayingStream, players: List<Player>): Player? {
    val player = { id: String -> players.firstOrNull { it.playerId == id } }
    if (setting != ServerSetting.DSP) return player(playing.queueId)
    val outputs = playing.details.audioProcessing?.outputs.orEmpty()
    val rendering = player(if (outputs.any { playing.speakerId in it.playerIds }) playing.speakerId else playing.leaderId)
    /* Before 2.11 a group player with a single member uses that member's DSP. */
    val onlyMember = rendering?.takeIf { it.type == "group" }?.let { (it.groupMembers - it.playerId).singleOrNull() }
    return onlyMember?.let(player) ?: rendering
}
