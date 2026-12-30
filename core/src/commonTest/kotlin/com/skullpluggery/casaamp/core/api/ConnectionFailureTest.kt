package com.skullpluggery.casaamp.core.api

import kotlin.test.Test
import kotlin.test.assertEquals

private class UnknownHostException(message: String) : Exception(message)
private class SSLHandshakeException : Exception("music.example.com")
private class SocketTimeoutException : Exception("192.0.2.7:8095")
private class ConnectException : Exception()
private class ProtocolException(message: String) : Exception(message)

class ConnectionFailureTest {
    @Test
    fun anErrorIsToldByItsKind() = assertEquals(
        listOf(ConnectionTrouble.NAME_NOT_FOUND, ConnectionTrouble.TLS, ConnectionTrouble.TIMED_OUT, ConnectionTrouble.REFUSED, ConnectionTrouble.OTHER),
        listOf(UnknownHostException("music.example.com"), Exception(SSLHandshakeException()), SocketTimeoutException(), ConnectException(), IllegalStateException("x"))
            .map { connectionFailureOf(it).trouble },
    )

    @Test
    fun whatAProxyAnsweredShowsByItsStatusAlone() = assertEquals(
        ConnectionFailure(ConnectionTrouble.NOT_A_WEBSOCKET, httpStatus = 502, error = "ProtocolException"),
        connectionFailureOf(ProtocolException("Expected HTTP 101 response but was '502 Bad Gateway'")),
    )

    @Test
    fun noOtherNumberIsTakenForAStatus() =
        assertEquals(null, connectionFailureOf(ProtocolException("unexpected end of stream on music.example.com:443")).httpStatus)

    @Test
    fun aDropIsWhatNothingElseExplains() = assertEquals(ConnectionTrouble.DROPPED, connectionFailureOf(IllegalStateException(), otherwise = ConnectionTrouble.DROPPED).trouble)
}
