package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeBypassProfileSelectorTest {
    @Test
    fun refusesAutomaticProfileWhenNoEndpointReturnsAnHttpResponse() {
        val result = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    successfulHttpCheckCount = 0,
                    tlsPeerVerifiedCount = 7
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 0,
                    tlsPeerVerifiedCount = 6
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
                    tlsPeerVerifiedCount = 8
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 4,
                    tlsPeerVerifiedCount = 10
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
                    tlsPeerVerifiedCount = 8
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 9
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
                    tlsPeerVerifiedCount = 9
                ),
                YouTubeProfileProbeSummary(
                    profileId = 16,
                    successfulHttpCheckCount = 6,
                    tlsPeerVerifiedCount = 9
                )
            )
        )

        assertEquals(15, selected?.profileId)
    }
}
