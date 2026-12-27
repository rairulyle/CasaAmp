package com.skullpluggery.casaamp.core

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.MaSocketFactory
import com.skullpluggery.casaamp.core.session.MaSession
import com.skullpluggery.casaamp.core.session.SettingsSessionStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import java.io.File
import java.util.Properties
import kotlin.time.Duration.Companion.seconds

internal val playerTypes =
    setOf("player", "multi_channel", "stereo_pair", "group", "protocol", "display", "visualizer", "light", "source", "controller", "unknown")

internal fun hostOf(url: String) =
    url.trim().substringAfter("://").takeWhile { it !in "/?#" }.substringAfterLast('@').substringBeforeLast(':').lowercase()

/* Opt-in, against the real server of local.properties. Its address and credentials stay there: a failure names the
   step and the exception's type only, and `requirePrivate` guards whatever is written. */
abstract class LiveServerTest(deviceName: String, sockets: (MaSocketFactory) -> MaSocketFactory = { it }) {
    private val live = System.getenv("CASAAMP_LIVE") == "1"
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    protected val http = HttpClient(OkHttp) { install(WebSockets) }
    protected val store = SettingsSessionStore(MapSettings())
    protected val client = MaClient(sockets(KtorSocketFactory(http)), scope)
    protected val session = MaSession(client, store, deviceName, scope)
    private val properties by lazy { Properties().apply { File("../local.properties").reader().use(::load) } }
    protected val url: String by lazy { properties.getProperty("ma.url") }
    protected val username: String by lazy { properties.getProperty("ma.username") }
    protected val password: String by lazy { properties.getProperty("ma.password") }
    protected val host by lazy { hostOf(url) }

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

    protected suspend fun <T> step(name: String, block: suspend () -> T): T = try {
        block()
    } catch (e: Exception) {
        throw AssertionError("$name failed: ${e::class.simpleName}")
    }

    protected fun requirePrivate(text: String) {
        val lower = text.lowercase()
        check(host !in lower && username.lowercase() !in lower) { "privacy check failed" }
    }
}
