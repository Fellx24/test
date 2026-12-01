package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeConnectionDiagnosticTest {
    @Test
    fun keepsSearchingAfterTcpConnectWhenTlsFails() {
        val tlsFailure = YouTubeEndpointCheck(
            host = "www.youtube.com",
            tcpAddress = "192.0.2.1",
            tlsIssue = YouTubeProbeIssue.TLS_FAILED
        )
        val httpResponse = YouTubeEndpointCheck(
            host = "www.youtube.com",
            tcpAddress = "192.0.2.2",
            tlsProtocol = "TLSv1.3",
            tlsCipherSuite = "TLS_AES_128_GCM_SHA256",
            httpStatus = 403
        )

        assertEquals(httpResponse, choosePreferredProbeResult(tlsFailure, httpResponse))
    }

    @Test
    fun preservesTheMostAdvancedStageWhenLaterAddressFailsEarlier() {
        val httpFailure = YouTubeEndpointCheck(
            host = "www.youtube.com",
            tcpAddress = "192.0.2.1",
            tlsProtocol = "TLSv1.3",
            tlsCipherSuite = "TLS_AES_128_GCM_SHA256",
            httpIssue = YouTubeProbeIssue.HTTP_FAILED
        )
        val tcpFailure = YouTubeEndpointCheck(
            host = "www.youtube.com",
            tcpIssue = YouTubeProbeIssue.TCP_TIMEOUT
        )

        assertEquals(httpFailure, choosePreferredProbeResult(httpFailure, tcpFailure))
    }

    @Test
    fun prefersTlsHandshakeOverTcpOnlyResult() {
        val tcpOnly = YouTubeEndpointCheck(host = "www.youtube.com", tcpAddress = "192.0.2.1")
        val tlsVerified = YouTubeEndpointCheck(
            host = "www.youtube.com",
            tcpAddress = "192.0.2.2",
            tlsProtocol = "TLSv1.2",
            tlsCipherSuite = "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256",
            httpIssue = YouTubeProbeIssue.HTTP_TIMEOUT
        )

        assertEquals(tlsVerified, choosePreferredProbeResult(tcpOnly, tlsVerified))
    }
}
