package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.audio.NotBitPerfectReason as Reason
import com.skullpluggery.casaamp.core.model.AudioFormat
import com.skullpluggery.casaamp.core.model.Player
import com.skullpluggery.casaamp.core.playback.PlayingStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val living = Player("living", type = "player", name = "Living Room", groupMembers = listOf("living", "kitchen"))
private val kitchen = Player("kitchen", type = "player", name = "Kitchen", syncedTo = "living")
private val serverSide = listOf(Reason.Dsp, Reason.PlaybackSpeed(1.5), Reason.Overlay, Reason.Normalisation, Reason.Crossfade)

class PathFixTest {
    private fun fixes(
        reasons: List<Reason>,
        playing: PlayingStream = PlayingStream(stream(playerIds = listOf("living")), "living", "living", "living"),
        players: List<Player> = listOf(living, kitchen),
        scopes: Set<String>? = setOf("*"),
        matchingHelps: Boolean = false,
        ratesLeftOut: List<Int> = emptyList(),
    ) = pathFixesOf(reasons, playing, players, scopes, matchingHelps, ratesLeftOut)

    private fun Map<Reason, PathFix>.holders() = values.map { (it as PathFix.Server).playerId }

    private fun Map<Reason, PathFix>.allowed() = values.map { it as PathFix.Server }.filter { it.allowed }.map { it.setting }

    @Test fun everySettingOfTheServerNamesThePlayerThatHoldsIt() {
        assertEquals(
            listOf(ServerSetting.DSP, ServerSetting.SPEED, ServerSetting.AMBIENT_SOUND, ServerSetting.NORMALISATION, ServerSetting.CROSSFADE)
                .map { PathFix.Server(it, "living", "Living Room", allowed = true) },
            fixes(serverSide).values.toList(),
        )
    }

    @Test fun inAGroupTheQueueIsTheLeadersAndTheDspTheSpeakersOwn() {
        val playing = { ids: List<String> -> PlayingStream(stream(playerIds = ids), "kitchen", "living", "living") }
        assertEquals(listOf("kitchen", "living", "living", "living", "living"), fixes(serverSide, playing(listOf("living", "kitchen"))).holders())
        assertEquals(listOf("living"), fixes(listOf(Reason.Dsp), playing(listOf("living"))).holders())
    }

    @Test fun aGroupPlayerWithOneMemberUsesThatMembersDsp() {
        val party = Player("party", type = "group", name = "Party", groupMembers = listOf("kitchen"))
        val playing = PlayingStream(stream(playerIds = listOf("party")), "party", "party", "party")
        assertEquals(listOf("kitchen", "party"), fixes(listOf(Reason.Dsp, Reason.Normalisation), playing, listOf(party, kitchen)).holders())
    }

    @Test fun whatTheAccountMayNotChangeIsMarked() {
        assertEquals(listOf(ServerSetting.SPEED, ServerSetting.AMBIENT_SOUND, ServerSetting.CROSSFADE), fixes(serverSide, scopes = setOf("queues.control")).allowed())
        assertEquals(emptyList(), fixes(serverSide, scopes = setOf("players.read")).allowed())
        assertEquals(5, fixes(serverSide, scopes = null).allowed().size, "the server decides")
    }

    @Test fun theVolumeAndWhatNoSettingCausesHaveNoFix() {
        val unfixable = listOf(
            Reason.LossySource(320, PathVerdict.FAIR), Reason.LossyDelivery(null, PathVerdict.FAIR), Reason.Resampled(96000, 48000),
            Reason.ReducedDepth(24, 16), Reason.ChannelsChanged(2, 1), Reason.ChannelRouting("FL"), Reason.VoiceOver, Reason.InAppVolume(50),
            Reason.Muted, Reason.ServerUnconfirmed, Reason.OutputNotDetected,
            Reason.Bluetooth, Reason.TimingAdjusted,
        )
        assertEquals(emptyMap(), fixes(unfixable, matchingHelps = true))
    }

    @Test fun aRateTheDacTakesIsOfferedTheSettingThatSendsIt() {
        val dac = OutputFormat(48_000, 24, fromDevice = true, mixerFormats = listOf(48_000, 96_000, 192_000).map { MixerFormat(it, 24) })
        val local = { codec: SpeakerCodec -> LocalStage(null, dac, 100, muted = false, SpeakerRequest(codec, 24)) }
        val sentAs = { codec: String? -> PlayingStream(stream(playerIds = listOf("living"), delivered = codec?.let { AudioFormat(it, 48_000, 24) }), "living", "living", "living") }
        val left = ratesLeftOut(sentAs("flac"), local(SpeakerCodec.FLAC), highRates = false)
        assertEquals(listOf(96_000, 192_000), left)
        val converted = Reason.Resampled(192_000, 48_000)
        assertEquals(mapOf<Reason, PathFix>(converted to PathFix.HighSampleRates), fixes(listOf(converted), ratesLeftOut = left))
        assertEquals(emptyMap(), fixes(listOf(Reason.Resampled(176_400, 48_000), Reason.Resampled(44_100, 48_000)), ratesLeftOut = left))
        val following = PlayingStream(stream(playerIds = listOf("living", "kitchen")), "kitchen", "living", "living")
        assertEquals(emptyMap(), fixes(listOf(converted), following, ratesLeftOut = left), "the leader's rate is sent to all")
        assertEquals(emptyList(), ratesLeftOut(sentAs("flac"), local(SpeakerCodec.FLAC), highRates = true))
        assertEquals(emptyList(), ratesLeftOut(sentAs("opus"), local(SpeakerCodec.OPUS), highRates = false))
        assertEquals(emptyList(), ratesLeftOut(sentAs("flac"), null, highRates = false))
        assertEquals(emptyList(), ratesLeftOut(sentAs("s16le"), local(SpeakerCodec.FLAC), highRates = false), "a fixed format of the server's")
        assertEquals(left, ratesLeftOut(sentAs("s24le"), local(SpeakerCodec.PCM), highRates = false))
    }

    @Test fun matchingIsNoFixForAResampleItWouldLeave() {
        val resampled = Reason.OutputResampled(48000, 44100)
        val reduced = Reason.OutputReducedDepth(24, 16)
        assertTrue(matchingHelps(OutputFormat(44100, 16, fromDevice = true), matchOutput = false, StreamFormat.LOSSLESS))
        assertEquals(mapOf<Reason, PathFix>(reduced to PathFix.MatchOutput), fixes(listOf(resampled, reduced), matchingHelps = true))
    }

    @Test fun theOutputHasAFixOnlyWhereMatchingItHelps() {
        val output = Reason.OutputResampled(44100, 48000)
        assertEquals(mapOf<Reason, PathFix>(output to PathFix.MatchOutput), fixes(listOf(output), matchingHelps = true))
        assertEquals(emptyMap(), fixes(listOf(output)))
        val sixteenBit = OutputFormat(48000, 16, fromDevice = true)
        assertTrue(matchingHelps(sixteenBit, matchOutput = false, StreamFormat.LOSSLESS))
        assertFalse(matchingHelps(sixteenBit, matchOutput = true, StreamFormat.LOSSLESS))
        assertFalse(matchingHelps(sixteenBit.copy(bitDepth = 24), matchOutput = false, StreamFormat.LOSSLESS))
        assertFalse(matchingHelps(null, matchOutput = false, StreamFormat.LOSSLESS))
        assertEquals(
            listOf(StreamFormat.LOSSLESS, StreamFormat.AUTOMATIC),
            StreamFormat.entries.filter { matchingHelps(sixteenBit, matchOutput = false, it) },
            "a chosen codec is not matched to the output",
        )
    }
}
