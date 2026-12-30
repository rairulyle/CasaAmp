package com.skullpluggery.casaamp.signin

import com.skullpluggery.casaamp.core.api.MaClient
import com.skullpluggery.casaamp.core.server.CheckedServer
import com.skullpluggery.casaamp.core.session.BrowserMethod
import com.skullpluggery.casaamp.core.session.Handover
import com.skullpluggery.casaamp.core.session.SignInCalls
import com.skullpluggery.casaamp.core.session.SignInOffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceSignInTest {
    private val portal = FakePortal()
    private val server = FakeSignInServer()
    private val ended = mutableListOf<String>()
    private var lan: String? = "192.0.2.20"

    private fun TestScope.newSignIn() = DeviceSignIn(portal, { lan }, { testTexts }, SignInCalls(MaClient(server, backgroundScope), "CasaAmp on Test"), { ended += it.token }, backgroundScope, StandardTestDispatcher(testScheduler))

    private fun DeviceSignIn.startHome() = start(CheckedServer("https://music.example.com", "Home", "srv"), "CasaAmp on Test")

    private val withHomeAssistant = SignInOffer(password = false, inBrowser = listOf(BrowserMethod("homeassistant", "Home Assistant")))

    private fun TestScope.signingInElsewhere(): DeviceSignIn = newSignIn().also {
        it.start(CheckedServer("https://music.example.com", "Home", "srv"), "CasaAmp on Test", withHomeAssistant)
        runCurrent()
        backgroundScope.launch { target = portal.links!!.start(0, "http://192.0.2.20:40001/CODE0001/return") }
        advanceTimeBy(1); runCurrent()
        assertEquals("https://ha.example.com/authorize", target)
    }

    private var target: String? = null

    @Test fun anotherDeviceSignsInElsewhereAndComesBack() = runTest {
        val signIn = signingInElsewhere()
        val secret = server.returnUrl!!.removePrefix("http://192.0.2.20:40001/CODE0001/return/")
        assertNull(portal.links!!.returned("made-up", "code=stolen"))
        assertEquals(true, portal.open)
        portal.links!!.returned(secret, "code=tok-1")!!()
        assertEquals("tok-1", signIn.tokens.first().token)
        assertEquals(DeviceSignIn.State.Received, signIn.state.value)
        assertEquals(false, portal.open)
        assertNull(portal.links!!.returned(secret, "code=tok-2"))
    }

    @Test fun ofTwoDevicesTheFirstBackSignsInAndTheOthersTokenIsEnded() = runTest {
        val signIn = signingInElsewhere()
        val first = server.returnUrl!!.substringAfterLast('/')
        backgroundScope.launch { portal.links!!.start(0, "http://192.0.2.20:40001/CODE0001/return") }
        advanceTimeBy(1); runCurrent()
        val second = server.returnUrl!!.substringAfterLast('/')
        val links = portal.links!!
        assertEquals(true, links.awaited)
        links.returned(first, "code=tok-1")!!()
        assertEquals("tok-1", signIn.tokens.first().token)
        assertEquals(true, links.awaited)
        links.returned(second, "code=tok-2")!!()
        runCurrent()
        assertEquals(listOf("tok-2"), ended)
        assertEquals(false, links.awaited)
    }

    /* Its secret cannot be guessed, so whoever spends the code's guesses does not take the sign-in away with it. */
    @Test fun aBrowserThatWasSentElsewhereStillSignsInOnceTheCodeWasSpent() = runTest {
        val signIn = signingInElsewhere()
        portal.end(SignInPortal.Outcome.Expired); runCurrent()
        assertEquals(DeviceSignIn.State.Expired, signIn.state.value)
        portal.links!!.returned(server.returnUrl!!.substringAfterLast('/'), "code=tok-1")!!()
        assertEquals("tok-1", signIn.tokens.first().token)
        assertEquals(emptyList(), ended)
    }

    @Test fun aTokenThatComesOnceTheScreenIsGoneIsEnded() = runTest {
        val screen = CoroutineScope(backgroundScope.coroutineContext + Job())
        val signIn = DeviceSignIn(portal, { lan }, { testTexts }, SignInCalls(MaClient(server, backgroundScope), "CasaAmp on Test"), { ended += it.token }, screen, StandardTestDispatcher(testScheduler))
        signIn.startHome(); runCurrent()
        screen.cancel(); runCurrent()
        portal.end(SignInPortal.Outcome.Token("after"))
        assertEquals(listOf("after"), ended)
    }

    @Test fun aRefusalElsewhereLeavesTheCodeForAnotherTry() = runTest {
        val signIn = signingInElsewhere()
        portal.links!!.returned(server.returnUrl!!.substringAfterLast('/'), "error=access_denied")!!()
        runCurrent()
        assertIs<DeviceSignIn.State.Waiting>(signIn.state.value)
        assertEquals(null, portal.links!!.start(7, "http://192.0.2.20:40001/CODE0001/return"))
    }

    @Test fun unavailableWithoutALanAddress() = runTest {
        lan = null
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        assertEquals(DeviceSignIn.State.Unavailable, signIn.state.value)
        assertEquals(emptyList(), portal.hosts)
    }

    @Test fun unavailableWhenThePortCannotBeOpened() = runTest {
        portal.refuse = true
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        assertEquals(DeviceSignIn.State.Unavailable, signIn.state.value)
    }

    @Test fun waitingShowsTheAddressWithTheCode() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        assertEquals(DeviceSignIn.State.Waiting("http://192.0.2.20:40001/CODE0001", "CODE0001"), signIn.state.value)
        assertEquals(listOf("192.0.2.20"), portal.hosts)
        val html = portal.page!!.html
        assertEquals(true, "\"server\":\"https://music.example.com\"" in html && "\"deviceName\":\"CasaAmp on Test\"" in html)
    }

    @Test fun startIsIdempotentForTheSameServer() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        val waiting = signIn.state.value
        signIn.startHome(); runCurrent()
        assertEquals(waiting, signIn.state.value)
        assertEquals(1, portal.hosts.size)
        signIn.start(CheckedServer("https://other.example.com", "Other", "srv-2"), "CasaAmp on Test"); runCurrent()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(signIn.state.value).code)
    }

    @Test fun stopForgetsTheCode() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        signIn.stop(); runCurrent()
        assertEquals(DeviceSignIn.State.Off, signIn.state.value)
        assertEquals(false, portal.open)
        signIn.startHome(); runCurrent()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(signIn.state.value).code)
    }

    @Test fun aStopRightAfterAStartLeavesNothingOpen() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); signIn.stop(); runCurrent()
        assertEquals(DeviceSignIn.State.Off, signIn.state.value)
        assertEquals(false, portal.open)
    }

    @Test fun expiredOffersANewCodeOnStart() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        portal.end(SignInPortal.Outcome.Expired); runCurrent()
        assertEquals(DeviceSignIn.State.Expired, signIn.state.value)
        signIn.startHome(); runCurrent()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(signIn.state.value).code)
    }

    @Test fun expiresAfterTenMinutesEvenWithNoRequest() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        advanceTimeBy(CODE_LIFETIME.inWholeMilliseconds - 1); runCurrent()
        assertIs<DeviceSignIn.State.Waiting>(signIn.state.value)
        advanceTimeBy(2); runCurrent()
        assertEquals(DeviceSignIn.State.Expired, signIn.state.value)
        assertEquals(false, portal.open)
    }

    private fun TestScope.passAddressCheck() {
        advanceTimeBy(ADDRESS_CHECK_INTERVAL.inWholeMilliseconds); runCurrent()
    }

    @Test fun aNewLanAddressRestartsThePageOnIt() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        passAddressCheck()
        assertEquals(listOf("192.0.2.20"), portal.hosts)
        lan = "192.0.2.77"
        passAddressCheck()
        assertEquals(DeviceSignIn.State.Waiting("http://192.0.2.77:40002/CODE0002", "CODE0002"), signIn.state.value)
        assertEquals(listOf("192.0.2.20", "192.0.2.77"), portal.hosts)
    }

    @Test fun thePageFollowsTheHomeNetworkGoingAwayAndComingBack() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        lan = null
        passAddressCheck()
        assertEquals(DeviceSignIn.State.Unavailable, signIn.state.value)
        assertEquals(false, portal.open)
        lan = "192.0.2.20"
        passAddressCheck()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(signIn.state.value).code)
    }

    @Test fun aNewLanAddressOpensNothingOnceThePageHasEnded() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        portal.end(SignInPortal.Outcome.Expired); runCurrent()
        lan = "192.0.2.77"
        passAddressCheck()
        assertEquals(DeviceSignIn.State.Expired, signIn.state.value)
        signIn.startHome(); runCurrent()
        signIn.stop(); runCurrent()
        lan = "192.0.2.20"
        passAddressCheck()
        assertEquals(DeviceSignIn.State.Off, signIn.state.value)
        assertEquals(false, portal.open)
    }

    @Test fun aTokenIsHandedOverOnceWithTheServerItIsFor() = runTest {
        val signIn = newSignIn()
        val received = mutableListOf<Handover>()
        backgroundScope.launch { signIn.tokens.collect { received += it } }
        signIn.startHome(); runCurrent()
        portal.end(SignInPortal.Outcome.Token("tok")); runCurrent()
        assertEquals(DeviceSignIn.State.Received, signIn.state.value)
        assertEquals(listOf("srv" to "tok"), received.map { it.server.serverId to it.token })
        assertEquals("Handover(…)", received.single().toString())
        signIn.startHome(); runCurrent()
        assertEquals("CODE0002", assertIs<DeviceSignIn.State.Waiting>(signIn.state.value).code)
    }

    @Test fun anOutcomeFromAReplacedRunIsIgnored() = runTest {
        val signIn = newSignIn()
        signIn.startHome(); runCurrent()
        signIn.stop(); runCurrent()
        portal.end(SignInPortal.Outcome.Token("late")); runCurrent()
        assertEquals(DeviceSignIn.State.Off, signIn.state.value)
        val received = mutableListOf<Handover>()
        backgroundScope.launch { signIn.tokens.collect { received += it } }
        runCurrent()
        assertEquals(emptyList(), received)
        assertEquals(listOf("late"), ended)
    }

    @Test fun onlyAPrivateIpv4AddressOnTheHomeNetworkIsUsed() {
        fun ip(vararg bytes: Int) = InetAddress.getByAddress(bytes.map { it.toByte() }.toByteArray())
        val v6 = InetAddress.getByAddress(ByteArray(16).also { it[0] = 0xfd.toByte(); it[15] = 1 })
        assertEquals("192.168.1.20", lanAddressOf(true, listOf(v6, ip(192, 168, 1, 20))))
        assertEquals("10.0.2.15", lanAddressOf(true, listOf(ip(10, 0, 2, 15))))
        assertEquals("172.16.4.2", lanAddressOf(true, listOf(ip(172, 16, 4, 2))))
        assertNull(lanAddressOf(false, listOf(ip(192, 168, 1, 20))))
        assertNull(lanAddressOf(true, listOf(ip(203, 0, 113, 5), ip(100, 64, 0, 1), ip(169, 254, 3, 4), ip(127, 0, 0, 1), v6)))
    }
}
