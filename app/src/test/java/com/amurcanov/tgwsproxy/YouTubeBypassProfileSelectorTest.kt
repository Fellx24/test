package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeBypassProfileSelectorTest {
    @Test
    fun skippedProfilesStayOutEvenAfterAllCandidatesAreExhausted() {
        val all = YouTubeBypassProfileCatalog.automaticProfileIds
        assertEquals(all.drop(2), automaticCandidates(all.take(2).toSet()))
        assertEquals(emptyList<Int>(), automaticCandidates(all.toSet()))
        assertEquals(all, automaticCandidates(emptySet()))
    }

    @Test
    fun onlyLowTrafficResultsOfferSkipping() {
        assertEquals(true, YouTubeMediaCheckResult.NO_BYTES_SEEN.canSkipProfile())
        assertEquals(true, YouTubeMediaCheckResult.INSUFFICIENT_DATA.canSkipProfile())
        assertEquals(false, YouTubeMediaCheckResult.COUNTER_UNAVAILABLE.canSkipProfile())
        assertEquals(false, YouTubeMediaCheckResult.GOOGLEVIDEO_TCP_TRAFFIC_SEEN.canSkipProfile())
    }

    @Test
    fun rejectsIncompleteProfilesEvenWhenTheirCombinedCoverageLooksGood() {
        val preview = YouTubeProfileProbeSummary(1, 21, 24, setOf("i.ytimg.com", "youtubei.googleapis.com"))
        val media = YouTubeProfileProbeSummary(2, 20, 23, setOf("redirector.googlevideo.com"))
        val both = YouTubeProfileProbeSummary(3, 2, 2, requiredYouTubeHosts)
        assertNull(selectAutomaticYouTubeProfile(listOf(preview, media)))
        assertEquals(both, selectAutomaticYouTubeProfile(listOf(preview, media, both)))
    }

    @Test
    fun rejectsDeniedThrottledAndFailedRequests() {
        for (code in listOf(null, 100, 401, 403, 429, 451, 500, 503)) {
            assertEquals("HTTP $code", false, acceptsYouTubeProbe(code))
        }
        for (code in listOf(204, 302, 400, 404, 405)) {
            assertEquals("HTTP $code", true, acceptsYouTubeProbe(code))
        }
    }

    @Test
    fun refusesAutomaticProfileWhenNoEndpointReturnsAnHttpResponse() {
        val result = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    successfulHttpCheckCount = 0,
                    tlsPeerVerifiedCount = 7,
                    respondingHosts = emptySet()
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 0,
                    tlsPeerVerifiedCount = 6,
                    respondingHosts = emptySet()
                )
            )
        )

        assertNull(result)
    }

    @Test
    fun selectsProfileWithTheMostSuccessfulEndpointChecks() {
        val selected = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    successfulHttpCheckCount = 7,
                    tlsPeerVerifiedCount = 8,
                    respondingHosts = requiredYouTubeHosts
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 4,
                    tlsPeerVerifiedCount = 10,
                    respondingHosts = requiredYouTubeHosts
                )
            )
        )

        assertEquals(10, selected?.profileId)
    }

    @Test
    fun usesVerifiedTlsCountToBreakTiesInHttpResponses() {
        val selected = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 8,
                    respondingHosts = requiredYouTubeHosts
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 9,
                    respondingHosts = requiredYouTubeHosts
                )
            )
        )

        assertEquals(11, selected?.profileId)
    }

    @Test
    fun keepsPreferredOrderWhenProbeResultsAreEqual() {
        val selected = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 15,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 9,
                    respondingHosts = requiredYouTubeHosts
                ),
                YouTubeProfileProbeSummary(
                    profileId = 16,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 9,
                    respondingHosts = requiredYouTubeHosts
                )
            )
        )

        assertEquals(15, selected?.profileId)
    }
}
