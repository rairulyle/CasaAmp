package com.skullpluggery.casaamp.core.playback

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.Fixtures
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val UP = "volume_up"
private const val MUTE = "volume_mute"

@OptIn(ExperimentalCoroutinesApi::class)
class VolumeKeysTest {
    private val server = FakeMaServer()
    private var playersJson = Fixtures.PLAYERS
    private var reply: () -> Reply = { Reply.Ok(null) }
    private val sent = mutableListOf<String>()
    private var failures = 0

    init {
        server.on("players/all") { Reply.Ok(maJson.parseToJsonElement(playersJson)) }
        server.on("player_queues/all") { Reply.Ok(maJson.parseToJsonElement(Fixtures.QUEUES)) }
        listOf(UP, "volume_down", MUTE, "group_volume_up", "group_volume_down", "group_volume_mute", "volume_set").forEach { command ->
            server.on("players/cmd/$command") { args ->
                sent += listOfNotNull(command, args!!["player_id"]!!.jsonPrimitive.content, args["muted"]?.jsonPrimitive?.content, args["volume_level"]?.jsonPrimitive?.content).joinToString(" ")
                reply()
            }
        }
    }

    private inner class Keys(private val scope: TestScope, val speaker: SelectedSpeaker, val keys: VolumeKeys) {
        fun down(key: VolumeKey, repeat: Int = 0, inCall: Boolean = false) = keys.down(key, repeat, scope.testScheduler.currentTime, inCall) { work ->
            scope.backgroundScope.launch {
                try {
                    work()
                } catch (_: MaException) {
                    failures++
                }
            }
        }.also { scope.runCurrent() }

        fun tap(key: VolumeKey) = down(key) to keys.up(key)

        fun hold(key: VolumeKey, millis: Long) = (0..millis / 50).map { repeat ->
            if (repeat > 0) scope.advanceTimeBy(50)
            down(key, repeat.toInt())
        }

        fun select(id: String) {
            speaker.select(id)
            scope.runCurrent()
        }
    }

    private suspend fun TestScope.keys(): Keys {
        server.on("time") { Reply.Ok(JsonPrimitive(1_700_000_010.5)) }
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val players = PlayersRepository(signedIn.client, signedIn.session, backgroundScope)
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        val settings = MapSettings()
        val speaker = SelectedSpeaker(players, queues, clock, signedIn.session, settings, Preferences(settings), backgroundScope)
        runCurrent()
        return Keys(this, speaker, VolumeKeys(speaker, backgroundScope)).also { runCurrent() }
    }

    private suspend fun TestScope.living(level: Int, muted: Boolean = false) {
        val json = Fixtures.LIVING_ROOM.replace("\"volume_level\":35", "\"volume_level\":$level").replace("\"volume_muted\":false", "\"volume_muted\":$muted")
        server.push("""{"event":"player_updated","object_id":"living","data":$json}""")
        runCurrent()
    }

    @Test fun everyPressCountsAndShowsAtOnce() = runTest {
        reply = { Reply.Silent }
        val keys = keys()
        assertNull(keys.keys.shown.value)
        repeat(3) { assertEquals(true to true, keys.tap(VolumeKey.UP)) }
        assertEquals(List(3) { "$UP living" }, sent)
        assertEquals("Living Room" to 44, keys.keys.shown.value?.let { it.name to it.level })
    }

    @Test fun whatIsShownInPlaceIsWhatTheKeysAskedFor() = runTest {
        reply = { Reply.Silent }
        val keys = keys()
        keys.tap(VolumeKey.UP)
        assertEquals(keys.keys.shown.value, keys.keys.target.value)
        keys.tap(VolumeKey.MUTE)
        assertEquals(true, keys.keys.target.value?.muted)
        assertEquals(keys.keys.shown.value, keys.keys.target.value)
        advanceTimeBy(1_600); runCurrent()
        assertNull(keys.keys.shown.value)
        assertEquals("living", keys.keys.target.value?.playerId)
    }

    @Test fun whatTheServerReportsReplacesTheGuess() = runTest {
        val keys = keys()
        keys.tap(VolumeKey.UP)
        living(40)
        assertEquals(38, keys.keys.shown.value?.level)
        advanceTimeBy(1_100); runCurrent()
        assertEquals(40, keys.keys.shown.value?.level)
        advanceTimeBy(1_600); runCurrent()
        assertNull(keys.keys.shown.value)
        living(50)
        assertNull(keys.keys.shown.value, "changed by someone else")
    }

    @Test fun aHeldKeyStepsAtAnEvenPace() = runTest {
        val keys = keys()
        assertTrue(keys.hold(VolumeKey.UP, 600).all { it })
        assertEquals(5, sent.size)
    }

    @Test fun aHeldKeyWaitsForASlowSpeaker() = runTest {
        reply = { Reply.Silent }
        val keys = keys()
        assertTrue(keys.hold(VolumeKey.UP, 1_000).all { it })
        assertEquals(1, sent.size)
    }

    @Test fun aHoldStaysWithTheSpeakerItBeganOn() = runTest {
        val keys = keys()
        keys.down(VolumeKey.UP)
        keys.select("kitchen")
        advanceTimeBy(500)
        assertTrue(keys.down(VolumeKey.UP, repeat = 5))
        assertEquals(listOf("$UP living"), sent)
        assertNull(keys.keys.shown.value)
        assertTrue(keys.keys.up(VolumeKey.UP))
    }

    @Test fun aKeyThatChangesNothingIsTheSystems() = runTest {
        playersJson = "[${Fixtures.PATIO}]"
        val keys = keys()
        VolumeKey.entries.forEach { assertEquals(false to false, keys.tap(it)) }
        assertFalse(keys.down(VolumeKey.UP, repeat = 3), "held since before")
        assertEquals(emptyList(), sent)
        assertNull(keys.keys.shown.value)
    }

    @Test fun duringACallTheKeysAreTheCalls() = runTest {
        val keys = keys()
        assertFalse(keys.down(VolumeKey.UP, inCall = true))
        assertFalse(keys.keys.up(VolumeKey.UP))
        assertEquals(emptyList(), sent)
    }

    @Test fun withoutAConnectionTheKeysAreTheSystems() = runTest {
        val keys = keys()
        server.drop(); runCurrent()
        assertFalse(keys.down(VolumeKey.UP))
    }

    @Test fun muteShowsAtOnceAndASecondPressTakesItBack() = runTest {
        val keys = keys()
        keys.tap(VolumeKey.MUTE)
        assertEquals(true, keys.keys.shown.value?.muted)
        keys.down(VolumeKey.MUTE, repeat = 1)
        keys.tap(VolumeKey.MUTE)
        assertEquals(false, keys.keys.shown.value?.muted)
        assertEquals(listOf("$MUTE living true", "$MUTE living false"), sent)
    }

    @Test fun louderUnmutesFirst() = runTest {
        val keys = keys()
        living(35, muted = true)
        keys.tap(VolumeKey.UP)
        assertEquals(35 to false, keys.keys.shown.value?.let { it.level to it.muted })
        keys.tap(VolumeKey.UP)
        assertEquals(listOf("$MUTE living false", "$UP living"), sent)
    }

    @Test fun aRefusedPressGoesBackToTheServersLevel() = runTest {
        reply = { Reply.Fail(22, "not allowed") }
        val keys = keys()
        assertTrue(keys.down(VolumeKey.UP))
        assertEquals(1, failures)
        assertEquals(35, keys.keys.shown.value?.level)
        keys.tap(VolumeKey.MUTE)
        assertEquals(false, keys.keys.shown.value?.muted)
    }

    @Test fun aGroupMovesAndMutesAsOne() = runTest {
        playersJson = listOf(
            Fixtures.LIVING_ROOM.replace("\"group_members\":[]", "\"group_members\":[\"living\",\"kitchen\"]"),
            Fixtures.KITCHEN.replace("\"synced_to\":null", "\"synced_to\":\"living\""),
        ).joinToString(",", "[", "]")
        val keys = keys()
        keys.select("kitchen")
        keys.tap(VolumeKey.UP)
        assertEquals(VolumeTarget("living", "Living Room", followers = 1, grouped = true, level = 38, muted = false, canMute = true), keys.keys.shown.value)
        assertEquals(38, keys.speaker.speakers.value.first { it.playerId == "living" }.volumeLevel)
        assertEquals(24, keys.speaker.speakers.value.first { it.playerId == "kitchen" }.volumeLevel)
        keys.tap(VolumeKey.DOWN)
        keys.tap(VolumeKey.MUTE)
        assertEquals(listOf("group_volume_up living", "group_volume_down living", "group_volume_mute living true"), sent)
    }

    private fun TestScope.fromSystem(keys: Keys, key: VolumeKey) = keys.keys.fromSystem(key, testScheduler.currentTime) { work -> backgroundScope.launch { work() } }.also { runCurrent() }

    @Test fun theSystemsPressesSendWhatTheKeysSendAndShowNoPill() = runTest {
        val keys = keys()
        assertTrue(listOf(VolumeKey.UP, VolumeKey.DOWN, VolumeKey.MUTE, VolumeKey.UP).all { key -> advanceTimeBy(300); fromSystem(keys, key) })
        assertEquals(listOf("$UP living", "volume_down living", "$MUTE living true", "$MUTE living false"), sent)
        assertNull(keys.keys.shown.value)
    }

    @Test fun aKeyHeldForTheSystemStepsAtAnEvenPace() = runTest {
        val keys = keys()
        repeat(13) { fromSystem(keys, VolumeKey.UP); advanceTimeBy(50) }
        assertEquals(5, sent.size)
    }

    @Test fun aSliderSetsTheLevelOfASpeakerAndShowsNoPill() = runTest {
        val keys = keys()
        val target = keys.speaker.volumeTarget.value!!
        keys.speaker.moveVolume(target, by = 5)
        keys.speaker.moveVolume(target, by = 0)
        keys.speaker.toggleMuted(target)
        runCurrent()
        assertEquals(listOf("volume_set living 40", "$MUTE living true"), sent)
        assertNull(keys.keys.shown.value)
    }

    @Test fun aSliderMovesAGroupByTheServersSteps() = runTest {
        playersJson = listOf(
            Fixtures.LIVING_ROOM.replace("\"group_members\":[]", "\"group_members\":[\"living\",\"kitchen\"]"),
            Fixtures.KITCHEN.replace("\"synced_to\":null", "\"synced_to\":\"living\""),
        ).joinToString(",", "[", "]")
        val keys = keys()
        val target = keys.speaker.volumeTarget.value!!
        keys.speaker.moveVolume(target, by = -6)
        keys.speaker.toggleMuted(target)
        assertEquals(listOf("group_volume_down living", "group_volume_down living", "group_volume_mute living true"), sent)
    }

    @Test fun louderUnmutesFirstWithASliderToo() = runTest {
        val keys = keys()
        living(35, muted = true)
        keys.speaker.moveVolume(keys.speaker.volumeTarget.value!!, by = 5)
        keys.speaker.moveVolume(keys.speaker.volumeTarget.value!!, by = -5)
        assertEquals(listOf("$MUTE living false", "volume_set living 30"), sent)
    }
}
