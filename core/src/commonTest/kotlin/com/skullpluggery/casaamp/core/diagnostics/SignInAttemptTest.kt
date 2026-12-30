package com.skullpluggery.casaamp.core.diagnostics

import com.skullpluggery.casaamp.core.api.CallOutcome
import com.skullpluggery.casaamp.core.api.ConnectionFailure
import com.skullpluggery.casaamp.core.api.ConnectionTrouble
import com.skullpluggery.casaamp.core.session.SignInError
import com.skullpluggery.casaamp.core.session.SignInMethod
import com.skullpluggery.casaamp.core.session.SignInResult
import kotlin.test.Test
import kotlin.test.assertEquals

class SignInAttemptTest {
    private val begun = SignInAttempt(SignInMethod.PASSWORD, "https://music.example.com", 0)
    private val unreachable = SignInResult.Failed(SignInError.UNREACHABLE)
    private fun failing(trouble: ConnectionTrouble, status: Int? = null) = begun.failed(ConnectionFailure(trouble, status)).ended(unreachable).words

    @Test
    fun theStepWhereItStoppedIsNamed() = assertEquals(
        listOf(
            "failed, at finding the server's name, UNREACHABLE, NAME_NOT_FOUND",
            "failed, at connecting, UNREACHABLE, REFUSED",
            "failed, at the server's greeting, UNREACHABLE, NOT_A_WEBSOCKET, HTTP 502",
        ),
        listOf(failing(ConnectionTrouble.NAME_NOT_FOUND), failing(ConnectionTrouble.REFUSED), failing(ConnectionTrouble.NOT_A_WEBSOCKET, 502)),
    )

    @Test
    fun aRefusedTokenAndRefusedDataAreToldApart() {
        val loggedIn = begun.called("auth/login", CallOutcome.Answered)
        assertEquals("failed, at the token, FAILED, refused with error 23", loggedIn.called("auth", CallOutcome.Refused(23)).ended(SignInResult.Failed(SignInError.FAILED)).words)
        val accepted = loggedIn.called("auth", CallOutcome.Answered).ended(SignInResult.Success)
        assertEquals("accepted", accepted.words)
        assertEquals("accepted, then the first data failed, no reply", accepted.called("players/all", CallOutcome.NoReply).words)
    }

    @Test
    fun whatComesAfterItIsOfAnotherMatter() {
        val accepted = begun.ended(SignInResult.Success).called("players/all", CallOutcome.Answered)
        assertEquals(accepted, accepted.failed(ConnectionFailure(ConnectionTrouble.DROPPED)).called("player_queues/all", CallOutcome.NoConnection))
        val failed = begun.ended(unreachable)
        assertEquals(failed, failed.called("players/all", CallOutcome.Answered))
    }

    @Test
    fun oneThatWasCancelledOrGoesOnSaysSo() =
        assertEquals(listOf("failed, cancelled", "still at it"), listOf(begun.ended(null).words, begun.words))
}
