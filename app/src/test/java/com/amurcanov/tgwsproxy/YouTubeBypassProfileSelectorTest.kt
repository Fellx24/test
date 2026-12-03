package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeBypassProfileSelectorTest {
    @Test
    fun refusesAutomaticProfileWhenNoVideoCdnProbeCompleted() {
        val result = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    googleVideoReachable = false,
                    youtubeHomeReachable = true,
                    youtubeApiReachable = true,
                    reachableCount = 6,
                    tlsPeerVerifiedCount = 7
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    googleVideoReachable = false,
                    youtubeHomeReachable = true,
                    youtubeApiReachable = false,
                    reachableCount = 4,
                    tlsPeerVerifiedCount = 6
                )
            )
        )

        assertNull(result)
    }

    @Test
    fun prioritizesGoogleVideoReachabilityOverMoreControlPlaneResponses() {
        val selected = selectAutomaticYouTubeProfile(
            listOf(
                YouTubeProfileProbeSummary(
                    profileId = 10,
                    googleVideoReachable = false,
                    youtubeHomeReachable = true,
                    youtubeApiReachable = true,
                    reachableCount = 7,
                    tlsPeerVerifiedCount = 7
                ),
                YouTubeProfileProbeSummary(
                    profileId = 11,
                    googleVideoReachable = true,
                    youtubeHomeReachable = false,
                    youtubeApiReachable = false,
                    reachableCount = 2,
                    tlsPeerVerifiedCount = 2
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
                    googleVideoReachable = true,
                    youtubeHomeReachable = true,
                    youtubeApiReachable = true,
                    reachableCount = 7,
                    tlsPeerVerifiedCount = 7
                ),
                YouTubeProfileProbeSummary(
                    profileId = 16,
                    googleVideoReachable = true,
                    youtubeHomeReachable = true,
                    youtubeApiReachable = true,
                    reachableCount = 7,
                    tlsPeerVerifiedCount = 7
                )
            )
        )

        assertEquals(15, selected?.profileId)
    }
}
