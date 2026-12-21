package com.skullpluggery.casaamp.signin

import kotlinx.coroutines.ExperimentalCoroutinesApi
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

private class FakePortal : SignInPortal {
    var refuse = false
    val hosts = mutableListOf<String>()
    var open = false
    var page: DeviceSignInPage? = null
    private var onOutcome: ((SignInPortal.Outcome) -> Unit)? = null
    private var codes = 0

    override suspend fun open(host: String, page: (code: String) -> DeviceSignInPage, onOutcome: (SignInPortal.Outcome) -> Unit): SignInPortal.Opened? {
        hosts += host
        if (refuse) return null
        val code = "CODE%04d".format(++codes)
        this.page = page(code)
        this.onOutcome = onOutcome
        open = true
        return SignInPortal.Opened(40_000 + codes, code)
    }

    override fun close() {
        open = false
    }

    fun end(outcome: SignInPortal.Outcome) {
        open = false
        onOutcome?.invoke(outcome)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceSignInTest {
    private val portal = FakePortal()
    private var lan: String? = "192.168.1.20"

    private fun TestScope.newSignIn() = DeviceSignIn(portal, { lan }, { testTexts }, backgroundScope, StandardTestDispatcher(testScheduler))

    private fun DeviceSignIn.startHome() = start("https://music.example.com", "Home", "CasaAmp on Test")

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
        assertEquals(DeviceSignIn.State.Waiting("http://192.168.1.20:40001/CODE0001", "CODE0001"), signIn.state.value)
        assertEquals(listOf("192.168.1.20"), portal.hosts)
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
        signIn.start("https://other.example.com", "Other", "CasaAmp on Test"); runCurrent()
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

    @Test fun aTokenIsHandedOverOnceWithTheServerItIsFor() = runTest {
        val signIn = newSignIn()
        val received = mutableListOf<Handover>()
        backgroundScope.launch { signIn.tokens.collect { received += it } }
        signIn.startHome(); runCurrent()
        portal.end(SignInPortal.Outcome.Token("tok")); runCurrent()
        assertEquals(DeviceSignIn.State.Received, signIn.state.value)
        assertEquals(listOf("https://music.example.com" to "tok"), received.map { it.serverBaseUrl to it.token })
        assertEquals("Handover(https://music.example.com, …)", received.single().toString())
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
