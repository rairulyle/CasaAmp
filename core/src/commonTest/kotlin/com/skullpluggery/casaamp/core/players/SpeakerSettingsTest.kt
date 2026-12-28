package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val CAST = "kitchen-cast||protocol||output_channels"
private const val DLNA = "kitchen-dlna||protocol||output_channels"
private val EVERY_OPTION = listOf("stereo", "left", "right", "mono")

private fun entry(key: String, value: String?, options: List<String> = EVERY_OPTION, more: String = "") =
    """"$key":{"key":"$key","type":"string","default_value":"stereo","options":[${options.joinToString(",") { """{"value":"$it","title":"$it","disabled":false}""" }}],"value":${value?.let { "\"$it\"" }}$more}"""

private fun config(vararg entries: String) =
    """{"values":{${(entries.toList() + """"icon":{"key":"icon","type":"icon","default_value":"speaker","options":[],"value":null}""").joinToString(",")}},"provider":"cast","player_id":"kitchen","enabled":true,"name":null,"default_name":"Kitchen"}"""

@OptIn(ExperimentalCoroutinesApi::class)
class SpeakerSettingsTest {
    private val server = FakeMaServer()
    private val scopes = MutableStateFlow<Set<String>?>(null)
    private val saved = mutableListOf<JsonObject>()
    private var configJson = config(entry("output_channels", "stereo"))
    private var saveReply: () -> Reply = { Reply.Ok(maJson.parseToJsonElement(configJson)) }

    private suspend fun TestScope.settings(): SpeakerSettings {
        server.on("config/players/get") { Reply.Ok(maJson.parseToJsonElement(configJson)) }
        server.on("config/players/save") { args ->
            saved += args!!
            saveReply()
        }
        val signedIn = signedIn(server)
        val settings = SpeakerSettings(PlayersRepository(signedIn.client, signedIn.session, backgroundScope), scopes, signedIn.session, backgroundScope)
        runCurrent()
        return settings
    }

    private suspend fun TestScope.shown(vararg entries: String): ChannelSetting? {
        configJson = config(*entries)
        return settings().outputChannels("kitchen")
    }

    @Test fun aRenameSavesTheTrimmedName() = runTest {
        assertTrue(settings().rename("kitchen", "  Breakfast Bar "))
        assertEquals<Any>(maJson.parseToJsonElement("""{"player_id":"kitchen","values":{"name":"Breakfast Bar"}}"""), saved.single())
    }

    @Test fun aBlankNameIsNotSent() = runTest {
        assertFalse(settings().rename("kitchen", "   "))
        assertEquals(emptyList(), saved)
    }

    @Test fun theChannelsAreReadWithTheirDefault() = runTest {
        assertEquals(ChannelSetting(OutputChannels.LEFT), shown(entry("output_channels", "left")))
        assertEquals(ChannelSetting(OutputChannels.STEREO), shown(entry("output_channels", null)))
        assertEquals(ChannelSetting(OutputChannels.RIGHT), shown(entry(CAST, "right")))
    }

    @Test fun withoutTheEntryThereIsNoChoice() = runTest {
        assertNull(shown())
        assertNull(shown(entry("output_channels", "stereo", options = listOf("stereo", "mono"))))
        assertNull(shown(entry("output_channels", "stereo", more = ""","hidden":true""")))
        assertNull(shown(entry("output_channels", "stereo", more = ""","read_only":true""")))
    }

    @Test fun outputsThatDifferAndMonoShowNoneOfTheThree() = runTest {
        assertEquals(ChannelSetting(null), shown(entry(CAST, "left"), entry(DLNA, "stereo")))
        assertEquals(ChannelSetting(null), shown(entry("output_channels", "mono")))
    }

    @Test fun aChoiceGoesToEveryOutputOfTheSpeaker() = runTest {
        configJson = config(entry("output_channels", "stereo"), entry(CAST, "left"))
        val settings = settings()
        saveReply = { Reply.Ok(maJson.parseToJsonElement(config(entry("output_channels", "right"), entry(CAST, "right")))) }
        assertEquals(ChannelSetting(OutputChannels.RIGHT), settings.setOutputChannels("kitchen", OutputChannels.RIGHT))
        assertEquals<Any>(maJson.parseToJsonElement("""{"player_id":"kitchen","values":{"output_channels":"right","$CAST":"right"}}"""), saved.single())
    }

    @Test fun onlyWhoMayConfigurePlayersIsOfferedThem() = runTest {
        val settings = settings()
        assertTrue(settings.offered.value)
        scopes.value = setOf("config.players.read", "queues.control"); runCurrent()
        assertFalse(settings.offered.value)
        scopes.value = setOf("config.players.write"); runCurrent()
        assertTrue(settings.offered.value)
        scopes.value = setOf("*"); runCurrent()
        assertTrue(settings.offered.value)
    }

    @Test fun oneRefusalTakesThemAwayForThisAccount() = runTest {
        val settings = settings()
        saveReply = { Reply.Fail(3, "Invalid") }
        assertFailsWith<MaException> { settings.rename("kitchen", "Bar") }; runCurrent()
        assertTrue(settings.offered.value)
        saveReply = { Reply.Fail(22, "This command requires the config.players.write scope") }
        assertTrue(assertFailsWith<MaException> { settings.rename("kitchen", "Bar") }.isPermissionDenied); runCurrent()
        assertFalse(settings.offered.value)
    }

    @Test fun anotherAccountIsAskedAgain() = runTest {
        server.on("config/players/save") { Reply.Fail(22, "no") }
        val signedIn = signedIn(server)
        val settings = SpeakerSettings(PlayersRepository(signedIn.client, signedIn.session, backgroundScope), scopes, signedIn.session, backgroundScope)
        assertFailsWith<MaException> { settings.rename("kitchen", "Bar") }; runCurrent()
        assertFalse(settings.offered.value)
        signedIn.session.leave()
        signedIn.session.signIn("https://music.example.com", "guest", "pw"); runCurrent()
        assertTrue(settings.offered.value)
    }
}
