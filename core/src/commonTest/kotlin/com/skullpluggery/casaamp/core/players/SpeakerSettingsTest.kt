package com.skullpluggery.casaamp.core.players

import com.skullpluggery.casaamp.core.SignedIn
import com.skullpluggery.casaamp.core.api.FakeMaServer
import com.skullpluggery.casaamp.core.api.MaException
import com.skullpluggery.casaamp.core.api.Reply
import com.skullpluggery.casaamp.core.api.ServerClock
import com.skullpluggery.casaamp.core.api.maJson
import com.skullpluggery.casaamp.core.queues.QueuesRepository
import com.skullpluggery.casaamp.core.signedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

    private fun TestScope.settingsOf(signedIn: SignedIn): SpeakerSettings {
        val clock = ServerClock(signedIn.client, signedIn.session, backgroundScope) { 0.0 }
        val queues = QueuesRepository(signedIn.client, signedIn.session, clock, backgroundScope)
        return SpeakerSettings(PlayersRepository(signedIn.client, signedIn.session, backgroundScope), queues, scopes, signedIn.session, backgroundScope)
    }

    private suspend fun TestScope.settings(): SpeakerSettings {
        server.on("config/players/get") { Reply.Ok(maJson.parseToJsonElement(configJson)) }
        server.on("config/players/save") { args ->
            saved += args!!
            saveReply()
        }
        val signedIn = signedIn(server)
        val settings = settingsOf(signedIn)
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

    @Test fun whoControlsQueuesMaySwitchTheCrossfadeOnAndOffWithoutTheOtherSettings() = runTest {
        server.on("player_queues/all") {
            Reply.Ok(maJson.parseToJsonElement("""[{"queue_id":"kitchen","crossfade_enabled":false},{"queue_id":"attic"}]"""))
        }
        val sent = mutableListOf<JsonObject?>()
        server.on("player_queues/crossfade") { args ->
            sent += args
            Reply.Ok(null)
        }
        val settings = settings()
        suspend fun offer(vararg granted: String): SettingsOffer {
            scopes.value = granted.toSet(); runCurrent()
            return settings.offer.first()
        }
        assertEquals(listOf(true, false), offer("config.players.read", "queues.control").run { listOf(isFor("kitchen"), isFor("attic")) })
        assertFalse(offer("config.players.read", "queues.control").all)
        assertFalse(offer("config.players.read").isFor("kitchen"))
        assertTrue(offer("config.players.write").isFor("attic"))
        listOf(true, false).forEach { settings.setCrossfade("kitchen", it) }
        assertEquals<List<Any?>>(listOf(true, false).map { maJson.parseToJsonElement("""{"queue_id":"kitchen","crossfade_enabled":$it}""") }, sent.toList())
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

    private fun named(name: String?) {
        configJson = config().replace("\"name\":null", "\"name\":${name?.let { "\"$it\"" }}")
    }

    @Test fun aNameMusicAssistantHoldsFollowsTheDevicesNewOne() = runTest {
        named("Galley")
        settings().replaceHeldName("kitchen", " Breakfast Bar ")
        assertEquals<Any>(maJson.parseToJsonElement("""{"player_id":"kitchen","values":{"name":"Breakfast Bar"}}"""), saved.single())
    }

    @Test fun withoutAHeldNameNothingIsSaved() = runTest {
        val settings = settings()
        listOf(null, "").forEach {
            named(it)
            settings.replaceHeldName("kitchen", "Breakfast Bar")
        }
        server.on("config/players/get") { Reply.Fail(999, "No config found for player id kitchen") }
        settings.replaceHeldName("kitchen", "Breakfast Bar")
        assertEquals(emptyList(), saved)
    }

    @Test fun anAccountThatMayNotSaveIsNotSentOut() = runTest {
        named("Galley")
        scopes.value = setOf("config.players.read")
        settings().replaceHeldName("kitchen", "Breakfast Bar")
        assertEquals(emptyList(), saved)
    }

    @Test fun aHeldNameIsFixedOnlyForWhoMayNotChangeIt() = runTest {
        named("Galley")
        val settings = settings()
        val shown = MutableStateFlow<String?>("Galley")
        val fixed = mutableListOf<Boolean>()
        backgroundScope.launch { settings.nameFixed(MutableStateFlow("kitchen"), shown).collect(fixed::add) }
        runCurrent()
        assertEquals(listOf(false), fixed)
        scopes.value = setOf("config.players.read"); runCurrent()
        assertEquals(listOf(false, true), fixed)
        named(null)
        shown.value = "Kitchen"; runCurrent()
        assertEquals(listOf(false, true, false), fixed)
    }

    @Test fun aRefusalFixesTheHeldName() = runTest {
        named("Galley")
        val settings = settings()
        saveReply = { Reply.Fail(22, "This command requires the config.players.write scope") }
        assertFailsWith<MaException> { settings.replaceHeldName("kitchen", "Bar") }; runCurrent()
        assertTrue(settings.nameFixed(MutableStateFlow("kitchen"), MutableStateFlow("Galley")).first())
    }

    @Test fun anotherAccountIsAskedAgain() = runTest {
        server.on("config/players/save") { Reply.Fail(22, "no") }
        val signedIn = signedIn(server)
        val settings = settingsOf(signedIn)
        assertFailsWith<MaException> { settings.rename("kitchen", "Bar") }; runCurrent()
        assertFalse(settings.offered.value)
        signedIn.session.leave()
        signedIn.session.signIn("https://music.example.com", "guest", "pw"); runCurrent()
        assertTrue(settings.offered.value)
    }
}
