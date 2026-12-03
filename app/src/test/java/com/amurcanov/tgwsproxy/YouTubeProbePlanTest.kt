package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeProbePlanTest {
    @Test
    fun coversFlowsealYoutubeTargetsAndApplicationEndpointsOn443() {
        assertEquals(
            setOf(
                "www.youtube.com",
                "youtu.be",
                "i.ytimg.com",
                "redirector.googlevideo.com",
                "youtubei.googleapis.com",
                "jnn-pa.googleapis.com",
                "www.youtubekids.com",
                "music.youtube.com"
            ),
            YouTubeProbePlan.endpoints.map { it.host }.toSet()
        )
        assertTrue(YouTubeProbePlan.endpoints.all { it.port == 443 })
    }

    @Test
    fun checksDefaultTlsTls12AndTls13ForEveryEndpoint() {
        assertEquals(listOf(null, "TLSv1.2", "TLSv1.3"), YouTubeProbePlan.tlsProtocols)
        assertEquals(
            YouTubeProbePlan.endpoints.flatMap { endpoint ->
                YouTubeProbePlan.tlsProtocols.map { protocol -> YouTubeProbeAttempt(endpoint, protocol) }
            },
            YouTubeProbePlan.attempts
        )
    }
}
