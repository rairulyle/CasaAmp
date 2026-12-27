package com.skullpluggery.casaamp.core.audio

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.players.PlayersRepository
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/* As 2.10.16 and 2.11.1 store it; both take and give the same shape. */
private const val DSP_CONFIG = """{"enabled":true,"filters":[{"type":"parametric_eq","enabled":true,"preamp":-2.0,
    "per_channel_preamp":{"FL":0.5},"bands":[{"frequency":100.0,"q":0.7,"gain":3.0,"type":"low_shelf","enabled":true,"channel":"ALL"}]}],
    "input_gain":0.0,"output_gain":-2.0,"preset_id":"k3jd92ls"}"""

private const val SCOPES_2_10 = """{"admin":["*"],"user":["players.control","queues.control","config.players.read"],
    "guest":["players.read","queues.control"],"service":["config.players.write","queues.control"]}"""

private const val SCOPES_2_11 = """{"admin":["*"],"guest":["config.players.read","players.read","queues.read"],
    "household-tech":["config.players.read","config.players.write","queues.control"]}"""

@OptIn(ExperimentalCoroutinesApi::class)
class PathFixesTest {
    private val server = FakeMaServer()
    private val sent = mutableListOf<Pair<String, JsonObject?>>()

    init {
        server.on("config/players/dsp/get") { Reply.Ok(maJson.parseToJsonElement(DSP_CONFIG)) }
        listOf("config/player_queues/save", "config/players/dsp/save", "player_queues/crossfade", "player_queues/set_playback_speed", "player_queues/overlay")
            .forEach { command ->
                server.on(command) { args ->
                    sent += command to args
                    Reply.Ok(null)
                }
            }
    }

    private suspend fun TestScope.ready(): PathFixes {
        val signedIn = signedIn(server)
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { 0.0 }
        val fixes = PathFixes(
            signedIn.client,
            signedIn.session,
            PlayersRepository(signedIn.client, signedIn.session, backgroundScope),
            QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope),
            backgroundScope,
        )
        runCurrent()
        return fixes
    }

    private fun role(role: String, scopes: String) {
        server.on("auth/me") { Reply.Ok(maJson.parseToJsonElement("""{"user_id":"u","username":"dev","role":"$role"}""")) }
        server.on("auth/scopes") { Reply.Ok(maJson.parseToJsonElement(scopes)) }
    }

    private suspend fun PathFixes.change(setting: ServerSetting) = apply(PathFix.Server(setting, "living", "Living Room", allowed = true))

    private suspend fun TestScope.assertSent(setting: ServerSetting, command: String, args: String) {
        ready().change(setting)
        assertEquals(command to maJson.parseToJsonElement(args) as JsonObject?, sent.single())
    }

    @Test fun normalisationIsSwitchedOffForTheQueue() = runTest {
        assertSent(ServerSetting.NORMALISATION, "config/player_queues/save", """{"queue_id":"living","values":{"volume_normalization":"disabled"}}""")
    }

    @Test fun dspKeepsItsWholeSetupAndOnlySwitchesOff() = runTest {
        assertSent(
            ServerSetting.DSP,
            "config/players/dsp/save",
            """{"player_id":"living","config":${DSP_CONFIG.replaceFirst("\"enabled\":true", "\"enabled\":false")}}""",
        )
    }

    @Test fun crossfadeIsSwitchedOff() = runTest {
        assertSent(ServerSetting.CROSSFADE, "player_queues/crossfade", """{"queue_id":"living","crossfade_enabled":false}""")
    }

    @Test fun speedGoesBackToNormal() = runTest {
        assertSent(ServerSetting.SPEED, "player_queues/set_playback_speed", """{"queue_id":"living","speed":1.0}""")
    }

    @Test fun ambientSoundIsSwitchedOff() = runTest {
        assertSent(ServerSetting.AMBIENT_SOUND, "player_queues/overlay", """{"queue_id":"living","enabled":false}""")
    }

    @Test fun aRefusalReachesTheCaller() = runTest {
        server.on("config/players/dsp/save") { Reply.Fail(22, "This command requires the config.players.write scope") }
        assertEquals(true, assertFailsWith<MaException> { ready().change(ServerSetting.DSP) }.isPermissionDenied)
    }

    @Test fun theRoleSaysWhatTheAccountMayDo() = runTest {
        role("user", SCOPES_2_10)
        assertEquals(setOf("players.control", "queues.control", "config.players.read"), ready().scopes.value)
    }

    @Test fun aRoleAnAdminMadeUpHasItsOwnScopes() = runTest {
        role("household-tech", SCOPES_2_11)
        assertEquals(setOf("config.players.read", "config.players.write", "queues.control"), ready().scopes.value)
    }

    @Test fun withoutAnAnswerTheScopesStayUnknown() = runTest {
        assertNull(ready().scopes.value)
    }
}
