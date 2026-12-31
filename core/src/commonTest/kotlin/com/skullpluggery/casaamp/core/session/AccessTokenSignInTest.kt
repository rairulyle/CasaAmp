package com.skullpluggery.casaamp.core.session

import com.russhwolf.settings.MapSettings
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.diagnostics.Aliases
import com.skullpluggery.casaamp.core.diagnostics.DiagnosticsWatch
import com.skullpluggery.casaamp.core.diagnostics.LogRing
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val URL = "https://music.example.com"
private const val TOKEN = "eyJhbGciOiJIUzI1NiJ9.made-by-the-user.signature"

@OptIn(ExperimentalCoroutinesApi::class)
class AccessTokenSignInTest {
    private val server = FakeMaServer().apply {
        on("auth") { args ->
            if (args!!["token"]!!.jsonPrimitive.content == TOKEN) {
                Reply.Ok(buildJsonObject { put("authenticated", true); putJsonObject("user") { put("username", "listener") } })
            } else {
                Reply.Fail(23, "Invalid or expired token")
            }
        }
        on("auth/logout") { Reply.Ok(null) }
    }
    private val store = SettingsSessionStore(MapSettings())
    private lateinit var ring: LogRing
    private lateinit var watch: DiagnosticsWatch

    private fun TestScope.session(): MaSession {
        ring = LogRing { currentTime }
        watch = DiagnosticsWatch(ring, Aliases()) { currentTime }
        return MaSession(MaClient(server, backgroundScope), store, "CasaAmp test", backgroundScope, watcher = watch, now = { currentTime }).also { it.start() }
    }

    private suspend fun MaSession.signInBy(token: String) = signInWithToken(URL, "srv", token, SignInMethod.ACCESS_TOKEN)

    private fun commands() = server.received.map { it["command"]!!.jsonPrimitive.content }

    private fun assertUntold(token: String) {
        assertFalse(ring.lines.value.any { token in it.message }, "in the log")
        assertFalse(token in watch.lastSignIn.toString(), "in the sign-ins")
    }

    @Test fun anAcceptedTokenSignsInAndIsRememberedAsOne() = runTest {
        assertEquals(SignInResult.Success, session().signInBy(TOKEN))
        val account = store.load().accounts.single()
        assertEquals(listOf("listener", TOKEN), listOf(account.username, account.token))
        assertEquals(SignInMethod.ACCESS_TOKEN, account.signedIn?.method)
        assertUntold(TOKEN)
    }

    @Test fun aTokenTheServerDoesNotTakeSaysSoAndIsLeftAlone() = runTest {
        val session = session()
        listOf("not-a-token", "two words", "").forEach {
            assertEquals(SignInResult.Failed(SignInError.TOKEN_REJECTED), session.signInBy(it)); runCurrent()
        }
        assertFalse("auth/logout" in commands())
        assertUntold("not-a-token")
        assertTrue(store.load().accounts.isEmpty())
    }

    @Test fun aSignInThatFailsForAnotherReasonLeavesTheTokenAlone() = runTest {
        server.on("auth") { Reply.Fail(999, "broken") }
        assertEquals(SignInResult.Failed(SignInError.FAILED), session().signInBy(TOKEN)); runCurrent()
        assertFalse("auth/logout" in commands())
    }

    @Test fun signingOutForgetsTheTokenHereAndLeavesItAtTheServer() = runTest {
        val session = session()
        session.signInBy(TOKEN)
        session.signOut(); runCurrent()
        assertTrue(store.load().accounts.isEmpty())
        assertFalse("auth/logout" in commands())
    }

    @Test fun removingItsAccountOrReplacingItLeavesItAtTheServerToo() = runTest {
        val session = session()
        session.signInBy(TOKEN)
        val account = store.load().accounts.single()
        session.leave(); session.remove(account.id); runCurrent()
        assertTrue(store.load().accounts.isEmpty())
        session.signInBy(TOKEN)
        session.leave()
        server.on("auth") { Reply.Ok(buildJsonObject { put("authenticated", true); putJsonObject("user") { put("username", "listener") } }) }
        assertEquals(SignInResult.Success, session.signInWithToken(URL, "srv", "tok-new")); runCurrent()
        assertFalse("auth/logout" in commands())
    }
}
