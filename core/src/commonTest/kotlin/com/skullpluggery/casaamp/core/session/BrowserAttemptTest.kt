package com.skullpluggery.casaamp.core.session

import com.skullpluggery.casaamp.core.server.CheckedServer
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserAttemptTest {
    private val server = CheckedServer("https://music.example.com", "Home", "srv")
    private val secret = newSecret()
    private val released = BrowserAttempt(server, "https://ha.example.com/authorize", secret, state = null, verifier = null)
    private val coded = BrowserAttempt(server, "https://ha.example.com/authorize", secret, state = "n.state", verifier = "verifier")

    @Test fun theVerifierAndChallengeAreThoseOfTheStandard() = runTest {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        assertTrue(Regex("[0-9a-f]{64}").matches(secret))
        assertNotEquals(secret, newSecret())
    }

    @Test fun aReleasedServerReturnsTheToken() = assertEquals("tok.en-1", assertIs<BrowserReturn.Token>(released.read(secret, "code=tok.en-1")).token)

    @Test fun aReturnWithAnotherSecretIsNotThisSignIns() {
        listOf(newSecret(), "", secret.dropLast(1), secret + "0", secret.uppercase().replace('0', 'O')).forEach {
            assertNull(released.read(it, "code=forged"), it)
        }
    }

    @Test fun aOneTimeCodeNeedsTheStateOfTheSignIn() {
        listOf("code=c", "code=c&state=", "code=c&state=n.other", "code=c&state=n.state&state=n.other", "error=access_denied", "error=x&state=n.other").forEach {
            assertNull(coded.read(secret, it), it)
        }
        val code = assertIs<BrowserReturn.Code>(coded.read(secret, "code=c&state=n.state"))
        assertEquals(listOf("n.state", "c", "verifier"), listOf(code.state, code.code, code.verifier))
    }

    @Test fun aRefusalIsTakenOnlyForThisSignIn() =
        assertEquals(BrowserReturn.Refused, coded.read(secret, "error=access_denied&error_description=The+sign-in+was+cancelled&state=n.state"))

    @Test fun aReturnThatHoldsNoPlausibleTokenIsNone() {
        listOf("", "code=", "code=a%20b", "code=%0A", "code=" + "x".repeat(MAX_TOKEN_LENGTH + 1), "code=a&code=b").forEach {
            assertNull(released.read(secret, it), it.take(20))
        }
    }

    @Test fun nothingSecretIsPrinted() {
        val said = listOf(released, coded, coded.read(secret, "code=c0de&state=n.state"), released.read(secret, "code=t0ken")).joinToString()
        listOf(secret, "n.state", "verifier", "c0de", "t0ken", "example").forEach { assertFalse(it in said, it) }
    }
}
