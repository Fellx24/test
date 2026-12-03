package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.amurcanov.tgwsproxy.ui.YOUTUBE_METHOD_OPTIONS

class YouTubeBypassProfileCatalogTest {
    @Test
    fun settingsUiAndServiceShareEveryStableProfileId() {
        assertEquals(7, YouTubeBypassProfileCatalog.ORIGINAL_CLIENT_HELLO_PROFILE_ID)
        assertEquals(8, YouTubeBypassProfileCatalog.SNI_OFFSET_TWO_PROFILE_ID)
        assertEquals(9, YouTubeBypassProfileCatalog.RANDOMIZED_FAKE_TLS_PROFILE_ID)
        assertEquals(16, YouTubeBypassProfileCatalog.MAX_PROFILE_ID)
        assertEquals(YouTubeBypassProfileCatalog.MAX_PROFILE_ID, SettingsStore.MAX_YOUTUBE_BYPASS_PROFILE)
        assertEquals(YouTubeBypassProfileCatalog.profileIds, YoutubeVpnService.CANDIDATE_PROFILE_IDS)
        assertEquals(
            (10..16).toList() + (0..9).toList(),
            YouTubeBypassProfileCatalog.automaticProfileIds
        )
        assertEquals(
            (-1..YouTubeBypassProfileCatalog.MAX_PROFILE_ID).toSet(),
            YOUTUBE_METHOD_OPTIONS.map { it.first }.toSet()
        )
        assertTrue(
            YouTubeBypassProfileCatalog.profiles.all { profile ->
                YOUTUBE_METHOD_OPTIONS.any {
                    it.first == profile.id && it.second == profile.labelRes
                }
            }
        )
        assertTrue(
            YouTubeBypassProfileCatalog.profiles.none { profile ->
                profile.name.contains("flowseal", ignoreCase = true)
            }
        )
    }

    @Test
    fun catalogIdsStayContiguousAndSettingsBoundsCoverAllProfiles() {
        assertEquals((0..YouTubeBypassProfileCatalog.MAX_PROFILE_ID).toList(), YouTubeBypassProfileCatalog.profileIds)
        assertEquals(
            (-1..YouTubeBypassProfileCatalog.MAX_PROFILE_ID).toSet(),
            (-1..SettingsStore.MAX_YOUTUBE_BYPASS_PROFILE).toSet()
        )
    }
}
