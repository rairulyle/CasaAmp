package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.isServerSupported
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/* Opt-in check against a real server: the address and credentials stay in local.properties and
   failures are reported as step plus exception type only, so none of them reach the build output. */
class LiveServerSmokeTest {
    private val live = System.getenv("CASAAMP_LIVE") == "1"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val store = SettingsSessionStore(MapSettings())
    private val client = MaClient(KtorSocketFactory(http), scope)
    private val session = MaSession(client, store, "casaamp-smoke-test", scope)
    private val properties by lazy { Properties().apply { File("../local.properties").reader().use(::load) } }
    private val url by lazy { properties.getProperty("ma.url") }
    private val username by lazy { properties.getProperty("ma.username") }
    private val password by lazy { properties.getProperty("ma.password") }

    @Before
    fun requireLive() = assumeTrue(live)

    @After
    fun tearDown() {
        try {
            if (live) runBlocking { step("sign-out") { withTimeout(30.seconds) { session.signOut() } } }
        } finally {
            scope.cancel()
            http.close()
        }
    }

    @Test
    fun signsInThroughTheRealAddress() = liveTest {
        assertEquals(SignInResult.Success, step("sign-in") { session.signIn(url, username, password) })
        val ready = session.state.value as SessionState.Ready
        assertTrue(isServerSupported(ready.server))
        assertTrue(step("players/all") { client.call("players/all") is JsonArray })
        step("sign-out") { session.signOut() }
    }

    @Test
    fun sendspinProxyAcceptsTheToken() = liveTest {
        assertEquals(SignInResult.Success, step("sign-in") { session.signIn(url, username, password) })
        val socket = step("sendspin connect") { KtorSocketFactory(http).open(ServerAddress.parse(url)!!.sendspinUrl) }
        try {
            step("sendspin auth send") {
                socket.send("""{"type":"auth","token":"${store.load().active!!.token}","client_id":"casaamp-smoke-test"}""")
            }
            val accepted = step("sendspin auth reply") {
                val first = withTimeout(10.seconds) { socket.incoming.first() }
                maJson.parseToJsonElement(first).jsonObject["type"]!!.jsonPrimitive.content == "auth_ok"
            }
            assertTrue(accepted)
        } finally {
            runCatching { socket.close() }
        }
        step("sign-out") { session.signOut() }
    }

    @Test
    fun realServerRejectsAnInvalidToken() = liveTest {
        client.connect(ServerAddress.parse(url)!!)
        try {
            val connected = step("connect") { withTimeout(10.seconds) { client.state.filterIsInstance<ConnectionState.Connected>().first() } }
            val code = step("auth") {
                try {
                    client.call(
                        "auth",
                        buildJsonObject {
                            put("token", "casaamp-invalid-token")
                            put("device_name", "casaamp-smoke-test")
                        },
                        on = connected,
                    )
                    null
                } catch (e: MaException) {
                    e.errorCode
                }
            }
            assertTrue(code == 20 || code == 23, "error code $code")
        } finally {
            client.disconnect()
        }
    }

    private fun liveTest(block: suspend () -> Unit) = runBlocking { withTimeout(30.seconds) { block() } }

    private suspend fun <T> step(name: String, block: suspend () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw AssertionError("$name failed: ${e::class.simpleName}")
    }
}
