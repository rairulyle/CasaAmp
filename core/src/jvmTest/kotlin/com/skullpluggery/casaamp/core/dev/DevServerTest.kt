package com.skullpluggery.casaamp.core.dev

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.model.PlaybackState
import com.skullpluggery.casaamp.core.model.PlayerQueue
import com.skullpluggery.casaamp.core.model.QueueItem
import com.skullpluggery.casaamp.core.model.decodeList
import com.skullpluggery.casaamp.core.playback.SelectedSpeaker
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.yield
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

class DevServerTest {
    private val server = DevServer(0).apply { start() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val client = MaClient(KtorSocketFactory(http), scope)
    private val session = MaSession(client, SettingsSessionStore(MapSettings()), "casaamp-dev-test", scope)
    private val clock = ServerClock(client, session, scope) { System.currentTimeMillis() / 1000.0 }
    private val players = PlayersRepository(client, session, scope)
    private val queues = QueuesRepository(client, session, clock, scope)
    private val speaker = SelectedSpeaker(players, queues, clock, session, MapSettings(), scope)
    private val baseUrl = "http://127.0.0.1:${server.boundPort}"

    @After
    fun tearDown() {
        scope.cancel()
        http.close()
        server.stop()
    }

    @Test
    fun signsInAndListsSpeakers() = devTest {
        signIn()
        val speakers = speaker.speakers.awaitFirst { it.isNotEmpty() }
        assertEquals(listOf("Bedroom", "Kitchen", "Living Room", "Office"), speakers.map { it.name })
        assertFalse(speakers.single { it.name == "Office" }.available)
        assertEquals(6, players.players.value.size)
    }

    @Test
    fun wrongPasswordIsRejected() = devTest {
        session.start()
        assertEquals(SignInResult.Failed(SignInError.WRONG_CREDENTIALS), session.signIn(baseUrl, "demo", "nope"))
    }

    @Test
    fun playPauseRoundTrip() = devTest {
        signIn()
        val playing = speaker.nowPlaying.awaitFirst { it?.isPlaying == true }!!
        assertEquals(DevWorld.LIVING_ROOM, playing.speakerId)
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == false }
        speaker.playPause()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
    }

    @Test
    fun nextAdvancesTheCurrentItem() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.hasQueue == true }
        val before = queues.queues.value.getValue(DevWorld.LIVING_ROOM)
        val expected = queueItems(DevWorld.LIVING_ROOM)[before.currentIndex!! + 1]
        speaker.next()
        queues.queues.awaitFirst { it[DevWorld.LIVING_ROOM]?.currentItem?.queueItemId == expected.queueItemId }
        val after = speaker.nowPlaying.awaitFirst { it?.title == expected.title }!!
        assertTrue(after.isPlaying)
    }

    @Test
    fun removeAndMoveChangeTheQueueList() = devTest {
        signIn()
        speaker.watchQueue(true)
        val list = speaker.queueList.awaitFirst { it?.items?.size == 14 }!!
        val current = list.items.indexOfFirst { it.queueItemId == list.currentItemId }
        val removed = list.items[current + 2]
        speaker.remove(removed.queueItemId)
        val afterRemove = speaker.queueList.awaitFirst { it?.items?.size == 13 }!!
        assertTrue(afterRemove.items.none { it.queueItemId == removed.queueItemId })
        val moved = afterRemove.items[current + 5]
        speaker.move(moved.queueItemId, -2)
        val afterMove = speaker.queueList.awaitFirst { list ->
            list?.items?.getOrNull(current + 3)?.queueItemId == moved.queueItemId
        }!!
        assertEquals(13, afterMove.total)
        speaker.playNext(afterMove.items.last().queueItemId)
        speaker.queueList.awaitFirst { it?.items?.getOrNull(current + 1)?.queueItemId == afterMove.items.last().queueItemId }
    }

    @Test
    fun volumeChangeComesBackAsAnEvent() = devTest {
        signIn()
        val before = players.players.awaitFirst { list -> list.any { it.playerId == DevWorld.BEDROOM } }
            .single { it.playerId == DevWorld.BEDROOM }.volumeLevel!!
        client.call(
            "players/cmd/volume_set",
            buildJsonObject {
                put("player_id", DevWorld.BEDROOM)
                put("volume_level", before + 10)
            },
        )
        players.players.awaitFirst { list -> list.any { it.playerId == DevWorld.BEDROOM && it.volumeLevel == before + 10 } }
    }

    @Test
    fun delayedEventsFollowTheReply() = devTest {
        val delayed = DevServer(0, eventDelayMillis = 400).apply { start() }
        val delayedClient = MaClient(KtorSocketFactory(http), scope)
        val delayedSession = MaSession(delayedClient, SettingsSessionStore(MapSettings()), "casaamp-dev-test", scope)
        try {
            delayedSession.start()
            assertEquals(SignInResult.Success, delayedSession.signIn("http://127.0.0.1:${delayed.boundPort}", "demo", "demo"))
            coroutineScope {
                val bedroomUpdated = async {
                    delayedClient.events.first { it.event == "player_updated" && it.objectId == DevWorld.BEDROOM }
                    System.nanoTime()
                }
                yield()
                delayedClient.call(
                    "players/cmd/volume_set",
                    buildJsonObject {
                        put("player_id", DevWorld.BEDROOM)
                        put("volume_level", 70)
                    },
                )
                val replied = System.nanoTime()
                assertFalse(bedroomUpdated.isCompleted)
                assertTrue((bedroomUpdated.await() - replied).nanoseconds >= 300.milliseconds)
            }
        } finally {
            delayed.stop()
        }
    }

    @Test
    fun groupingKitchenWithLivingRoom() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.LIVING_ROOM }
        assertTrue(speaker.canGroup(DevWorld.KITCHEN))
        speaker.toggleGroup(DevWorld.KITCHEN)
        val grouped = players.players.awaitFirst { list ->
            list.any { it.playerId == DevWorld.KITCHEN && it.syncedTo == DevWorld.LIVING_ROOM }
        }
        assertEquals(listOf(DevWorld.LIVING_ROOM, DevWorld.KITCHEN), grouped.single { it.playerId == DevWorld.LIVING_ROOM }.groupMembers)
        val kitchen = grouped.single { it.playerId == DevWorld.KITCHEN }
        assertEquals(DevWorld.LIVING_ROOM, kitchen.activeSource)
        assertEquals(PlaybackState.PLAYING, kitchen.playbackState)
        speaker.selected.awaitFirst { it?.groupMembers?.contains(DevWorld.KITCHEN) == true }
        assertTrue(speaker.isGrouped(DevWorld.KITCHEN))
        speaker.toggleGroup(DevWorld.KITCHEN)
        val ungrouped = players.players.awaitFirst { list ->
            list.any { it.playerId == DevWorld.KITCHEN && it.syncedTo == null }
        }
        assertEquals(emptyList(), ungrouped.single { it.playerId == DevWorld.LIVING_ROOM }.groupMembers)
    }

    @Test
    fun transferMovesTheQueue() = devTest {
        signIn()
        speaker.nowPlaying.awaitFirst { it?.isPlaying == true }
        speaker.moveQueueTo(DevWorld.KITCHEN)
        val moved = queues.queues.awaitFirst { it[DevWorld.KITCHEN]?.itemCount == 14 && it[DevWorld.LIVING_ROOM]?.itemCount == 0 }
        assertEquals(PlaybackState.PLAYING, moved.getValue(DevWorld.KITCHEN).state)
        assertEquals(PlaybackState.IDLE, moved.getValue(DevWorld.LIVING_ROOM).state)
        val nowPlaying = speaker.nowPlaying.awaitFirst { it?.speakerId == DevWorld.KITCHEN }!!
        assertTrue(nowPlaying.isPlaying)
        assertEquals(14, queueItems(DevWorld.KITCHEN).size)
    }

    @Test
    fun imageproxyServesPngAndRejectsBadSize() = devTest {
        signIn()
        val proxyId = queueItems(DevWorld.LIVING_ROOM).first().image!!.proxyId!!
        val png = http.get("$baseUrl/imageproxy/$proxyId?size=256")
        assertEquals(HttpStatusCode.OK, png.status)
        assertEquals(ContentType.Image.PNG, png.contentType()?.withoutParameters())
        val image = ImageIO.read(ByteArrayInputStream(png.readRawBytes()))
        assertEquals(256, image.width)
        assertEquals(256, image.height)
        assertEquals(HttpStatusCode.BadRequest, http.get("$baseUrl/imageproxy/$proxyId?size=100").status)
        assertEquals(HttpStatusCode.BadRequest, http.get("$baseUrl/imageproxy/abc123?size=256").status)
        assertEquals(HttpStatusCode.NotFound, http.get("$baseUrl/imageproxy/${"0".repeat(64)}?size=256").status)
    }

    @Test
    fun infoReturnsTheHello() = devTest {
        val info = maJson.parseToJsonElement(http.get("$baseUrl/info").bodyAsText()).jsonObject
        assertEquals("2.10.16", info.getValue("server_version").jsonPrimitive.content)
        assertEquals("CasaAmp Dev", info.getValue("name").jsonPrimitive.content)
    }

    @Test
    fun commandBeforeAuthIsRejectedWith20() = devTest {
        connectWithoutAuth()
        assertEquals(20, errorCodeOf { client.call("players/all") })
        assertTrue(client.call("time")!!.jsonPrimitive.content.toDouble() > 0)
    }

    @Test
    fun wrongTokenIsRejectedWith23() = devTest {
        connectWithoutAuth()
        assertEquals(23, errorCodeOf { client.call("auth", buildJsonObject { put("token", "not-a-dev-token") }) })
    }

    @Test
    fun unknownCommandIsRejectedWith12() = devTest {
        signIn()
        assertEquals(12, errorCodeOf { client.call("players/cmd/teleport") })
    }

    @Test
    fun itemsArePagedWithLimitAndOffset() = devTest {
        signIn()
        val all = queueItems(DevWorld.LIVING_ROOM)
        val page = decodeList<QueueItem>(
            client.call(
                "player_queues/items",
                buildJsonObject {
                    put("queue_id", DevWorld.LIVING_ROOM)
                    put("limit", 5)
                    put("offset", 10)
                },
            ),
        )
        assertEquals(all.drop(10).take(4), page)
    }

    @Test
    fun playingQueueAdvancesWhenTheTrackEnds() {
        var now = 1_000.0
        val world = DevWorld(now = { now })
        val start = queueOf(world, DevWorld.LIVING_ROOM)
        val remaining = start.currentItem!!.duration!! - start.elapsedTime
        now += remaining + 1
        world.tick()
        val advanced = queueOf(world, DevWorld.LIVING_ROOM)
        assertEquals(start.currentIndex!! + 1, advanced.currentIndex)
        assertEquals(PlaybackState.PLAYING, advanced.state)
        assertEquals(start.elapsedTimeLastUpdated + remaining, advanced.elapsedTimeLastUpdated, 0.001)
        assertEquals(1.0, advanced.positionAt(now), 0.001)
        val bedroom = queueOf(world, DevWorld.BEDROOM)
        now += 120
        world.tick()
        assertEquals(bedroom, queueOf(world, DevWorld.BEDROOM))
    }

    @Test
    fun bigQueueIsOnKitchen() {
        val world = DevWorld(bigQueue = true)
        assertEquals(1_200, queueOf(world, DevWorld.KITCHEN).itemCount)
        assertEquals(0, queueOf(DevWorld(), DevWorld.KITCHEN).itemCount)
    }

    private fun queueOf(world: DevWorld, queueId: String): PlayerQueue =
        decodeList<PlayerQueue>(world.queues()).single { it.queueId == queueId }

    private suspend fun signIn() {
        session.start()
        assertEquals(SignInResult.Success, session.signIn(baseUrl, "demo", "demo"))
        session.state.awaitFirst { it is SessionState.Ready }
    }

    private suspend fun connectWithoutAuth() {
        client.connect(ServerAddress.parse(baseUrl)!!)
        client.state.filterIsInstance<ConnectionState.Connected>().first()
    }

    private suspend fun queueItems(queueId: String): List<QueueItem> = queues.items(queueId, 0)

    private suspend fun errorCodeOf(block: suspend () -> Unit): Int {
        try {
            block()
        } catch (e: MaException) {
            return e.errorCode
        }
        fail("expected an error reply")
    }

    private suspend fun <T> Flow<T>.awaitFirst(predicate: (T) -> Boolean): T = first(predicate)

    private fun devTest(block: suspend () -> Unit) = runBlocking { withTimeout(10.seconds) { block() } }
}
