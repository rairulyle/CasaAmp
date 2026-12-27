package com.skullpluggery.casaamp.core

import com.skullpluggery.casaamp.core.api.ConnectionState
import com.skullpluggery.casaamp.core.api.KtorSocketFactory
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.server.ServerAddress
import com.skullpluggery.casaamp.core.session.SessionState
import com.skullpluggery.casaamp.core.session.SignInResult
import com.skullpluggery.casaamp.core.session.isServerSupported
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LiveServerSmokeTest : LiveServerTest("casaamp-smoke-test") {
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
}
