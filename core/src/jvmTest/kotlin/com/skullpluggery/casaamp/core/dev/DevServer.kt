package com.skullpluggery.casaamp.core.dev

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

const val DEV_USERNAME = "demo"
const val DEV_PASSWORD = "demo"

/* Tokens carry a fixed prefix instead of living in a table, so a token issued before a restart
   still authenticates afterwards, the way a real server's stored tokens do. */
private const val TOKEN_PREFIX = "casaamp-dev-token-"

private val imageSizes = setOf(0, 80, 160, 256, 512, 1024)
private const val ORIGINAL_IMAGE_SIZE = 600
private val hexId = Regex("[0-9a-f]{64}")

private class Connection {
    val outgoing = Channel<String>(Channel.UNLIMITED)

    @Volatile var token: String? = null
}

class DevServer(private val port: Int, bigQueue: Boolean = false, private val eventDelayMillis: Long = 0) {
    private val subscribers = ConcurrentHashMap.newKeySet<Connection>()
    private val revokedTokens = ConcurrentHashMap.newKeySet<String>()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    /* Commands run synchronously on the thread that answers them, so the events a command emits can be held per thread. */
    private val heldEvents = ThreadLocal<MutableList<String>?>()

    val world = DevWorld(bigQueue) { event ->
        val text = event.toString()
        heldEvents.get()?.add(text) ?: broadcast(text)
    }

    var boundPort: Int = port
        private set

    private val commands: Map<String, (JsonObject) -> JsonElement?> = mapOf(
        "players/all" to { args -> world.players(args.bool("return_unavailable") ?: true) },
        "players/cmd/play_pause" to action { args -> world.playerPlayPause(args.text("player_id")) },
        "players/cmd/volume_set" to action { args -> world.volumeSet(args.text("player_id"), args.number("volume_level")) },
        "players/cmd/volume_mute" to action { args -> world.volumeMute(args.text("player_id"), args.flag("muted")) },
        "players/cmd/set_members" to action { args ->
            world.setMembers(args.text("target_player"), args.texts("player_ids_to_add"), args.texts("player_ids_to_remove"))
        },
        "player_queues/all" to { _ -> world.queues() },
        "player_queues/items" to { args ->
            world.items(args.text("queue_id"), args.number("limit", 500), args.number("offset", 0))
        },
        "player_queues/play_pause" to action { args -> world.queuePlayPause(args.text("queue_id")) },
        "player_queues/next" to action { args -> world.queueNext(args.text("queue_id")) },
        "player_queues/previous" to action { args -> world.queuePrevious(args.text("queue_id")) },
        "player_queues/skip" to action { args -> world.queueSkip(args.text("queue_id"), args.number("seconds", 10)) },
        "player_queues/seek" to action { args -> world.queueSeek(args.text("queue_id"), args.number("position", 10)) },
        "player_queues/play_index" to action { args ->
            world.queuePlayIndex(args.text("queue_id"), args.primitive("index"), args.number("seek_position", 0))
        },
        "player_queues/shuffle" to action { args -> world.queueShuffle(args.text("queue_id"), args.flag("shuffle_enabled")) },
        "player_queues/repeat" to action { args -> world.queueRepeat(args.text("queue_id"), args.text("repeat_mode")) },
        "player_queues/move_item" to action { args ->
            world.queueMoveItem(args.text("queue_id"), args.text("queue_item_id"), args.number("pos_shift", 1))
        },
        "player_queues/delete_item" to action { args ->
            world.queueDeleteItem(args.text("queue_id"), args.primitive("item_id_or_index"))
        },
        "player_queues/clear" to action { args -> world.queueClear(args.text("queue_id")) },
        "player_queues/transfer" to action { args ->
            world.queueTransfer(args.text("source_queue_id"), args.text("target_queue_id"), args.bool("auto_play"))
        },
    )

    private val sessionCommands = setOf("auth", "auth/login", "auth/logout", "time")
    private val readCommands = sessionCommands + setOf("players/all", "player_queues/all", "player_queues/items")

    fun start() {
        val started = embeddedServer(CIO, port = port, host = "127.0.0.1") { module() }.start(wait = false)
        server = started
        boundPort = runBlocking { started.engine.resolvedConnectors().first().port }
        background.launch {
            while (isActive) {
                world.tick()
                delay(250.milliseconds)
            }
        }
    }

    fun stop() {
        background.cancel()
        server?.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        server = null
    }

    private fun hello() = buildJsonObject {
        val url = "http://127.0.0.1:$boundPort"
        put("server_id", "casaamp-dev-0000000000000001")
        put("server_version", "2.10.16")
        put("schema_version", 65)
        put("min_supported_schema_version", 28)
        put("base_url", url)
        put("homeassistant_addon", false)
        put("onboard_done", true)
        put("name", "CasaAmp Dev")
        put("status", "running")
        put("internal_url", url)
        put("external_url", JsonNull)
        put("has_remote_access", false)
    }

    private fun Application.module() {
        install(WebSockets) { pingPeriodMillis = 25.seconds.inWholeMilliseconds }
        routing {
            get("/info") {
                call.response.header("Access-Control-Allow-Origin", "*")
                call.respondText(hello().toString(), ContentType.Application.Json)
            }
            get("/imageproxy/{id...}") { serveImage(call) }
            webSocket("/ws") { converse(this) }
        }
    }

    private suspend fun serveImage(call: ApplicationCall) {
        val id = call.parameters.getAll("id").orEmpty().joinToString("/").trimEnd('/').lowercase()
        if (!hexId.matches(id)) return call.respondText("Invalid image id", status = HttpStatusCode.BadRequest)
        val size = call.request.queryParameters["size"]?.let { it.toIntOrNull() ?: -1 } ?: 0
        if (size !in imageSizes) return call.respondText("Unsupported size $size", status = HttpStatusCode.BadRequest)
        if (!world.hasImage(id)) return call.respondText("Image not found", status = HttpStatusCode.NotFound)
        call.response.header("Cache-Control", "max-age=31536000")
        call.response.header("Access-Control-Allow-Origin", "*")
        call.respondBytes(gradientPng(id, if (size == 0) ORIGINAL_IMAGE_SIZE else size), ContentType.Image.PNG)
    }

    private suspend fun converse(socket: DefaultWebSocketServerSession) {
        val connection = Connection()
        val writer = socket.launch {
            for (text in connection.outgoing) socket.send(Frame.Text(text))
            socket.close()
        }
        connection.outgoing.trySend(hello().toString())
        try {
            for (frame in socket.incoming) {
                if (frame is Frame.Text) answer(connection, frame.readText())
            }
        } finally {
            subscribers.remove(connection)
            connection.outgoing.close()
            writer.join()
        }
    }

    private fun answer(connection: Connection, text: String) {
        val message = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
        val messageId = (message["message_id"] as? JsonPrimitive)?.content ?: return
        val command = (message["command"] as? JsonPrimitive)?.content.orEmpty()
        val args = message["args"] as? JsonObject ?: JsonObject(emptyMap())
        if (command !in readCommands) println("$command $args")
        val held = if (eventDelayMillis > 0) mutableListOf<String>() else null
        heldEvents.set(held)
        val reply = try {
            val result = execute(connection, command, args)
            buildJsonObject {
                put("message_id", messageId)
                put("result", result ?: JsonNull)
                put("partial", false)
            }
        } catch (e: DevError) {
            failure(messageId, e.code, e.message)
        } catch (e: Exception) {
            failure(messageId, 999, e.message)
        } finally {
            heldEvents.remove()
        }
        connection.outgoing.trySend(reply.toString())
        if (!held.isNullOrEmpty()) {
            background.launch {
                delay(eventDelayMillis)
                held.forEach(::broadcast)
            }
        }
        if (command == "auth/logout" && "result" in reply) disconnectToken(connection.token)
    }

    private fun broadcast(text: String) = subscribers.forEach { it.outgoing.trySend(text) }

    private fun failure(messageId: String, code: Int, details: String?) = buildJsonObject {
        put("message_id", messageId)
        put("error_code", code)
        put("details", details)
    }

    private fun execute(connection: Connection, command: String, args: JsonObject): JsonElement? {
        if (command !in sessionCommands && command !in commands) throw DevError(12, "Invalid command: $command")
        return when (command) {
            "time" -> JsonPrimitive(System.currentTimeMillis() / 1000.0)
            "auth/login" -> login(args)
            "auth" -> authenticate(connection, args)
            else -> {
                if (connection.token == null) throw DevError(20, "Authentication required")
                if (command == "auth/logout") {
                    revokedTokens += connection.token!!
                    null
                } else {
                    commands.getValue(command)(args)
                }
            }
        }
    }

    private fun login(args: JsonObject): JsonObject = buildJsonObject {
        val username = (args["username"] as? JsonPrimitive)?.content
        val password = (args["password"] as? JsonPrimitive)?.content
        if (username != DEV_USERNAME || password != DEV_PASSWORD) {
            put("success", false)
            put("error", "Invalid username or password")
        } else {
            put("success", true)
            put("access_token", TOKEN_PREFIX + UUID.randomUUID())
            put("user", user())
        }
    }

    private fun authenticate(connection: Connection, args: JsonObject): JsonObject {
        val token = (args["token"] as? JsonPrimitive ?: args["access_token"] as? JsonPrimitive)?.content
            ?: throw DevError(20, "Authentication required")
        if (!token.startsWith(TOKEN_PREFIX) || token in revokedTokens) throw DevError(23, "Invalid token")
        connection.token = token
        subscribers += connection
        return buildJsonObject {
            put("authenticated", true)
            put("user", user())
        }
    }

    private fun disconnectToken(token: String?) {
        subscribers.filter { it.token == token }.forEach { connection ->
            subscribers.remove(connection)
            connection.outgoing.close()
        }
    }

    private fun user() = buildJsonObject {
        put("user_id", "casaamp-dev-user")
        put("username", DEV_USERNAME)
        put("role", "admin")
        put("enabled", true)
        put("created_at", "2026-01-01T00:00:00+00:00")
        put("display_name", "Demo Listener")
        put("avatar_url", JsonNull)
        putJsonObject("preferences") {}
        put("provider_filter", JsonArray(emptyList()))
        put("player_filter", JsonArray(emptyList()))
    }
}

private fun missing(name: String) = DevError(3, "Missing argument: $name")

private fun JsonObject.primitive(name: String): JsonPrimitive = this[name] as? JsonPrimitive ?: throw missing(name)

private fun JsonObject.text(name: String): String = primitive(name).takeIf { it.isString }?.content ?: throw missing(name)

private fun JsonObject.texts(name: String): List<String> =
    (this[name] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }

private fun JsonObject.bool(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull

private fun JsonObject.flag(name: String): Boolean = bool(name) ?: throw missing(name)

private fun action(block: (JsonObject) -> Unit): (JsonObject) -> JsonElement? = { args ->
    block(args)
    null
}

private fun JsonObject.number(name: String, default: Int? = null): Int =
    (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: default ?: throw missing(name)

private fun gradientPng(id: String, size: Int): ByteArray {
    val from = id.substring(0, 6).toInt(16)
    val to = id.substring(6, 12).toInt(16)
    val image = BufferedImage(size, size, BufferedImage.TYPE_INT_RGB)
    val span = (2 * (size - 1)).coerceAtLeast(1).toDouble()
    val pixels = IntArray(size * size) { i -> mix(from, to, (i % size + i / size) / span) }
    image.setRGB(0, 0, size, size, pixels, 0, size)
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}

private fun mix(from: Int, to: Int, t: Double): Int =
    listOf(16, 8, 0).fold(0) { rgb, shift ->
        val a = (from shr shift) and 0xff
        val b = (to shr shift) and 0xff
        rgb or ((a + (b - a) * t).toInt() shl shift)
    }

fun main() {
    val server = DevServer(
        port = System.getenv("CASAAMP_DEV_PORT")?.toIntOrNull() ?: 8095,
        bigQueue = System.getenv("CASAAMP_DEV_BIG_QUEUE") == "1",
        eventDelayMillis = System.getenv("CASAAMP_DEV_EVENT_DELAY_MS")?.toLongOrNull() ?: 0,
    )
    server.start()
    Runtime.getRuntime().addShutdownHook(Thread(server::stop))
    println("CasaAmp dev server on http://127.0.0.1:${server.boundPort} (emulator: http://10.0.2.2:${server.boundPort})")
    println("Sign in as $DEV_USERNAME / $DEV_PASSWORD. Stop with Ctrl+C.")
    CountDownLatch(1).await()
}
