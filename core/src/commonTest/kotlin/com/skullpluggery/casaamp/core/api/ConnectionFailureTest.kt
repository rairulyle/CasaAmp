package com.skullpluggery.casaamp.core.api

import kotlin.test.Test
import kotlin.test.assertEquals

private class UnknownHostException(message: String) : Exception(message)
private class SSLHandshakeException(cause: Throwable? = null) : Exception("music.example.com", cause)
private class SSLPeerUnverifiedException : Exception("Hostname music.example.com not verified")
private class CertificateException(cause: Throwable? = null) : Exception("music.example.com", cause)
private class CertPathValidatorException(cause: Throwable? = null) : Exception("Trust anchor for certification path not found.", cause)
private class SunCertPathBuilderException : Exception("unable to find valid certification path to requested target")
private class CertificateExpiredException : Exception("NotAfter")
private class CertificateNotYetValidException : Exception("NotBefore")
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

    private fun assertUntrusted(error: String, failure: Throwable) =
        assertEquals(ConnectionFailure(ConnectionTrouble.CERTIFICATE_UNTRUSTED, error = error), connectionFailureOf(failure))

    @Test
    fun anUnknownAuthorityOrASelfSignedCertificateIsNotTrusted() {
        assertUntrusted("CertPathValidatorException", SSLHandshakeException(CertificateException(CertPathValidatorException())))
        assertUntrusted("SunCertPathBuilderException", SSLHandshakeException(SunCertPathBuilderException()))
    }

    @Test
    fun aCertificateOutsideItsTimeIsNotTrusted() {
        assertUntrusted("CertificateExpiredException", SSLHandshakeException(CertificateException(CertPathValidatorException(CertificateExpiredException()))))
        assertUntrusted("CertificateNotYetValidException", SSLHandshakeException(CertificateNotYetValidException()))
    }

    @Test
    fun aCertificateForAnotherHostIsNotTrusted() = assertUntrusted("SSLPeerUnverifiedException", Exception(SSLPeerUnverifiedException()))

    @Test
    fun aCertificateRefusedAtALaterAddressOfTheHostCounts() = assertUntrusted(
        "CertificateException",
        Exception(ConnectException().apply { addSuppressed(SSLHandshakeException(CertificateException())) }),
    )

    @Test
    fun anEncryptedConnectionThatFailsOtherwiseIsNotAboutTrust() =
        assertEquals(ConnectionFailure(ConnectionTrouble.TLS, error = "SSLHandshakeException"), connectionFailureOf(SSLHandshakeException()))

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
