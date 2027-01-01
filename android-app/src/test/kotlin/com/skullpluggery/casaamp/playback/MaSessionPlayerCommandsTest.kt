package com.skullpluggery.casaamp.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.common.util.concurrent.ListenableFuture
import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocket
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.playback.SystemControls
import com.skullpluggery.casaamp.core.playback.VolumeKeys
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.prefs.Preferences
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.StoredAccounts
import com.skullpluggery.casaamp.core.session.StoredSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import sun.misc.Unsafe
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private const val OWN = "own"
private const val LIVING = "living"
private const val SERVER_TIME = 1_700_000_000
private const val ELAPSED = 40

/* For two presses of a volume key not to be one that is held. */
private val apart = 300.milliseconds

private const val OWN_ALONE = """{"player_id":"$OWN","name":"Den","active_source":"$OWN"}"""
private const val OWN_FOLLOWING = """{"player_id":"$OWN","name":"Den","synced_to":"$LIVING"}"""
private const val OWN_WITHOUT_QUEUE = """{"player_id":"$OWN","name":"Den","active_source":"line_in"}"""
private const val LIVING_ROOM = """{"player_id":"$LIVING","name":"Living Room","active_source":"$LIVING"}"""
private const val LIVING_LOUD = """{"player_id":"$LIVING","name":"Living Room","active_source":"$LIVING","volume_level":35,"volume_muted":false}"""
private const val DEN_FOLLOWING = """{"player_id":"$OWN","name":"Den","synced_to":"$LIVING","volume_level":20,"volume_muted":false}"""
private const val LIVING_LOUD_LEADING =
    """{"player_id":"$LIVING","name":"Living Room","active_source":"$LIVING","group_members":["$LIVING","$OWN"],"volume_level":35,"volume_muted":false}"""
private const val LIVING_LEADING =
    """{"player_id":"$LIVING","name":"Living Room","active_source":"$LIVING","group_members":["$LIVING","$OWN"]}"""

private fun queue(id: String) =
    """{"queue_id":"$id","active":true,"items":6,"state":"paused","elapsed_time":$ELAPSED,"elapsed_time_last_updated":$SERVER_TIME,
        "current_item":{"queue_id":"$id","queue_item_id":"$id-1","name":"Neon Rain","duration":215}}"""

/* A book in chapters of ten minutes, at 40 seconds. */
private fun bookQueue(id: String) = queue(id).replace(
    "\"duration\":215",
    """"duration":1800,"media_item":{"item_id":"4","media_type":"audiobook","metadata":{"chapters":[{"position":1,"start":0},{"position":2,"start":600}]}}""",
)

private data class Sent(val command: String, val args: Map<String, String>)

private fun toQueue(command: String, queueId: String, vararg args: Pair<String, String>) =
    Sent("player_queues/$command", mapOf("queue_id" to queueId) + args)

private fun toPlayer(command: String, playerId: String, vararg args: Pair<String, String>) = Sent("players/cmd/$command", mapOf("player_id" to playerId) + args)

private class ScriptedSocket(private val players: List<String>, private val queues: (String) -> String) : MaSocket {
    private val frames = Channel<String>(Channel.UNLIMITED).apply { trySend("""{"server_id":"srv","server_version":"2.10.16","schema_version":65}""") }
    override val incoming = frames.receiveAsFlow()
    val sent = mutableListOf<Sent>()
    var refuses = false
    var holdsReplies = false
    private val held = mutableListOf<String>()

    override suspend fun send(text: String) {
        val frame = Json.parseToJsonElement(text).jsonObject
        val id = frame.getValue("message_id")
        val command = frame.getValue("command").jsonPrimitive.content
        val result = when (command) {
            "auth" -> """{"authenticated":true}"""
            "time" -> "$SERVER_TIME"
            "players/all" -> players.toString()
            "player_queues/all" -> listOf(OWN, LIVING).map(queues).toString()
            else -> "null"
        }
        val isPlayback = command.startsWith("players/cmd/") || (command.startsWith("player_queues/") && command != "player_queues/all")
        if (isPlayback) {
            sent += Sent(command, (frame["args"] as JsonObject).mapValues { (_, value) -> value.jsonPrimitive.content })
        }
        val reply = if (isPlayback && refuses) """{"message_id":$id,"error_code":999,"details":"no"}""" else """{"message_id":$id,"result":$result}"""
        if (isPlayback && holdsReplies) held += reply else frames.send(reply)
    }

    fun answer() = held.forEach { frames.trySend(it) }

    override suspend fun close() {
        frames.close()
    }
}

/* The player's constructor needs Android's main looper, which local tests do not have, and its command handlers use none
   of what the constructor sets up in media3: so the object is made without it, and the handlers are called as media3 does. */
private class Commands(val speaker: SelectedSpeaker, scope: CoroutineScope, uptime: () -> Long, start: (MediaItem?) -> Boolean = { false }, pause: () -> Boolean = { false }, other: Boolean = false) {
    private val player = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        .let { it.get(null) as Unsafe }
        .allocateInstance(MaSessionPlayer::class.java)
        .also {
            set(it, "speaker", speaker)
            set(it, "controls", SystemControls(speaker, MutableStateFlow(other), scope))
            set(it, "appScope", scope)
            set(it, "startAsked", start)
            set(it, "pauseAsked", pause)
            set(it, "mainScope", scope)
            set(it, "remoteVolume", speaker.volumeTarget)
            set(it, "volumeKeys", VolumeKeys(speaker, scope))
            set(it, "volumeDrag", VolumeDrag(speaker, speaker.volumeTarget))
            set(it, "uptime", uptime)
        }

    private fun set(target: Any, field: String, value: Any) =
        MaSessionPlayer::class.java.getDeclaredField(field).apply { isAccessible = true }.set(target, value)

    fun setPlayWhenReady(play: Boolean): ListenableFuture<*> =
        MaSessionPlayer::class.java.getDeclaredMethod("handleSetPlayWhenReady", Boolean::class.java)
            .apply { isAccessible = true }
            .invoke(player, play) as ListenableFuture<*>

    fun louder() = volume("handleIncreaseDeviceVolume", 0)

    fun quieter() = volume("handleDecreaseDeviceVolume", 0)

    fun mute(muted: Boolean) = volume("handleSetDeviceMuted", muted, 0)

    fun setVolume(level: Int) = volume("handleSetDeviceVolume", level, 0)

    private fun volume(handler: String, vararg args: Any): ListenableFuture<*> =
        MaSessionPlayer::class.java.getDeclaredMethod(handler, *args.map { it::class.javaPrimitiveType }.toTypedArray())
            .apply { isAccessible = true }
            .invoke(player, *args) as ListenableFuture<*>

    fun seek(command: Int, positionMs: Long = 0): ListenableFuture<*> =
        MaSessionPlayer::class.java.getDeclaredMethod("handleSeek", Int::class.java, Long::class.java, Int::class.java)
            .apply { isAccessible = true }
            .invoke(player, 1, positionMs, command) as ListenableFuture<*>
}

@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionPlayerCommandsTest {
    private lateinit var socket: ScriptedSocket

    private fun TestScope.commands(
        vararg players: String,
        selected: String = LIVING,
        start: (MediaItem?) -> Boolean = { false },
        pause: () -> Boolean = { false },
        other: Boolean = false,
        queues: (String) -> String = ::queue,
    ): Commands {
        socket = ScriptedSocket(players.toList(), queues)
        val store = SettingsSessionStore(MapSettings())
        store.save(StoredSession("https://music.example.com", "dev", "tok-1", "srv").let { StoredAccounts(listOf(it), it.id) })
        val client = MaClient({ socket }, backgroundScope)
        val session = MaSession(client, store, "CasaAmp test", backgroundScope)
        val clock = ServerClock(client, session, backgroundScope) { testScheduler.currentTime / 1000.0 }
        val settings = MapSettings("own_player_id" to OWN)
        val speaker = SelectedSpeaker(
            PlayersRepository(client, session, backgroundScope),
            QueuesRepository(client, session, clock, backgroundScope),
            clock,
            session,
            settings,
            Preferences(settings),
            backgroundScope,
        )
        session.start()
        runCurrent()
        speaker.select(selected)
        runCurrent()
        assertEquals(selected, speaker.selected.value?.playerId)
        return Commands(speaker, backgroundScope, { testScheduler.currentTime }, start, pause, other)
    }

    private fun TestScope.sentBy(command: () -> Unit): List<Sent> {
        advanceTimeBy(apart)
        socket.sent.clear()
        command()
        runCurrent()
        return socket.sent.toList()
    }

    private fun TestScope.assertEveryCommandGoesTo(queueId: String, commands: Commands) {
        mapOf<Sent, () -> Unit>(
            toQueue("resume", queueId) to { commands.setPlayWhenReady(true) },
            toQueue("pause", queueId) to { commands.setPlayWhenReady(false) },
            toQueue("seek", queueId, "position" to "90") to { commands.seek(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, 90_999) },
        ).forEach { (expected, command) -> assertEquals(listOf(expected), sentBy(command)) }
        listOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).forEach {
            assertEquals(listOf(toQueue("next", queueId)), sentBy { commands.seek(it) })
        }
        listOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).forEach {
            assertEquals(listOf(toQueue("previous", queueId)), sentBy { commands.seek(it) })
        }
    }

    @Test
    fun everyCommandGoesToThisDeviceThoughAnotherSpeakerIsSelected() = runTest {
        assertEveryCommandGoesTo(OWN, commands(OWN_ALONE, LIVING_ROOM))
    }

    @Test
    fun everyCommandGoesToTheSelectedSpeakerWhileTheControlsAreForIt() = runTest {
        val commands = commands(OWN_ALONE, LIVING_ROOM, other = true)
        assertEquals(listOf(toPlayer("play", LIVING)), sentBy { commands.setPlayWhenReady(true) })
        assertEquals(listOf(toPlayer("pause", LIVING)), sentBy { commands.setPlayWhenReady(false) })
        mapOf(Player.COMMAND_SEEK_TO_NEXT to "next", Player.COMMAND_SEEK_TO_PREVIOUS to "previous").forEach { (command, name) ->
            assertEquals(listOf(toQueue(name, LIVING)), sentBy { commands.seek(command) })
        }
        assertEquals(listOf(toQueue("seek", LIVING, "position" to "90")), sentBy { commands.seek(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, 90_999) })
        assertEquals(listOf(toQueue("seek", LIVING, "position" to "50")), sentBy { commands.seek(Player.COMMAND_SEEK_FORWARD) })
    }

    @Test
    fun everyCommandGoesToThisDeviceWhenItIsSelected() = runTest {
        assertEveryCommandGoesTo(OWN, commands(OWN_ALONE, LIVING_ROOM, selected = OWN))
    }

    @Test
    fun aGroupedDeviceSendsEveryCommandToItsLeadersQueue() = runTest {
        assertEveryCommandGoesTo(LIVING, commands(OWN_FOLLOWING, LIVING_LEADING, selected = OWN))
    }

    @Test
    fun forwardAndBackSkipTenSecondsFromWhereTheQueueIs() = runTest {
        val alone = commands(OWN_ALONE, LIVING_ROOM)
        assertEquals(listOf(toQueue("seek", OWN, "position" to "50")), sentBy { alone.seek(Player.COMMAND_SEEK_FORWARD) })
        val grouped = commands(OWN_FOLLOWING, LIVING_LEADING)
        assertEquals(listOf(toQueue("seek", LIVING, "position" to "30")), sentBy { grouped.seek(Player.COMMAND_SEEK_BACK) })
    }

    @Test
    fun aBookSkipsHalfAMinuteAndStepsByChapter() = runTest {
        val commands = commands(OWN_ALONE, LIVING_ROOM, queues = ::bookQueue)
        fun position(seconds: Int) = listOf(toQueue("seek", OWN, "position" to "$seconds"))
        assertEquals(position(70), sentBy { commands.seek(Player.COMMAND_SEEK_FORWARD) })
        assertEquals(position(40), sentBy { commands.seek(Player.COMMAND_SEEK_BACK) })
        assertEquals(position(600), sentBy { commands.seek(Player.COMMAND_SEEK_TO_NEXT) })
        assertEquals(position(0), sentBy { commands.seek(Player.COMMAND_SEEK_TO_PREVIOUS) })
    }

    @Test
    fun withoutAQueuePlayAndPauseGoToThePlayerAndTheRestNowhere() = runTest {
        val commands = commands(OWN_WITHOUT_QUEUE, LIVING_ROOM)
        assertEquals(listOf(toPlayer("play", OWN)), sentBy { commands.setPlayWhenReady(true) })
        assertEquals(listOf(toPlayer("pause", OWN)), sentBy { commands.setPlayWhenReady(false) })
        assertEquals(emptyList(), sentBy { commands.seek(Player.COMMAND_SEEK_TO_NEXT) })
        assertEquals(emptyList(), sentBy { commands.seek(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, 5_000) })
    }

    @Test
    fun aPlayAndAPauseAreToldApart() = runTest {
        val heard = mutableListOf<String>()
        val commands = commands(OWN_ALONE, LIVING_ROOM, start = { heard += "play $it"; true }, pause = { heard += "pause"; true })
        assertEquals(emptyList(), sentBy { commands.setPlayWhenReady(true) }, "taken over")
        assertEquals(emptyList(), sentBy { commands.setPlayWhenReady(true) })
        assertEquals(emptyList(), sentBy { commands.setPlayWhenReady(false) })
        assertEquals(listOf("play null", "play null", "pause"), heard)
    }

    @Test
    fun theVolumeGoesToTheSelectedSpeaker() = runTest {
        val commands = commands(OWN_ALONE, LIVING_LOUD)
        assertEquals(listOf(toPlayer("volume_up", LIVING)), sentBy { commands.louder() })
        assertEquals(listOf(toPlayer("volume_down", LIVING)), sentBy { commands.quieter() })
        assertEquals(listOf(toPlayer("volume_mute", LIVING, "muted" to "true")), sentBy { commands.mute(true) })
        assertEquals(listOf(toPlayer("volume_mute", LIVING, "muted" to "false")), sentBy { commands.mute(false) })
    }

    @Test
    fun theVolumeOfAGroupGoesToItsLeader() = runTest {
        val commands = commands(DEN_FOLLOWING, LIVING_LOUD_LEADING, selected = OWN)
        assertEquals(listOf(toPlayer("group_volume_up", LIVING)), sentBy { commands.louder() })
        assertEquals(listOf(toPlayer("group_volume_mute", LIVING, "muted" to "true")), sentBy { commands.mute(true) })
    }

    @Test
    fun theVolumeFollowsTheSelectedSpeaker() = runTest {
        val commands = commands(OWN_ALONE, LIVING_LOUD)
        commands.speaker.select(OWN)
        runCurrent()
        assertEquals(emptyList(), sentBy { commands.louder() }, "this device's own volume is the system's")
        assertTrue(commands.louder().isDone)
        commands.speaker.select(LIVING)
        runCurrent()
        assertEquals(listOf(toPlayer("volume_up", LIVING)), sentBy { commands.louder() })
    }

    @Test
    fun aDragSetsWhereItEndsAndLeavesOutWhatItPassed() = runTest {
        val commands = commands(OWN_ALONE, LIVING_LOUD)
        assertEquals(listOf(toPlayer("volume_set", LIVING, "volume_level" to "50")), sentBy {
            listOf(40, 45, 50).forEach { commands.setVolume(it) }
            advanceTimeBy(apart)
        })
    }

    @Test
    fun aPlayIsDoneOnceTheServerAnswers() = runTest {
        val commands = commands(OWN_ALONE, LIVING_ROOM)
        socket.holdsReplies = true
        val done = commands.setPlayWhenReady(true)
        runCurrent()
        assertFalse(done.isDone)
        socket.answer()
        runCurrent()
        assertTrue(done.isDone)
    }

    @Test
    fun aRefusedPlayStillEnds() = runTest {
        val commands = commands(OWN_ALONE, LIVING_ROOM)
        socket.refuses = true
        val done = commands.setPlayWhenReady(true)
        runCurrent()
        assertTrue(done.isDone)
        assertEquals(listOf(toQueue("resume", OWN)), socket.sent)
    }
}
