package com.amurcanov.tgwsproxy

/** Probe summary used to rank automatic candidates without treating metadata access as video access. */
internal data class YouTubeProfileProbeSummary(
    val profileId: Int,
    val googleVideoReachable: Boolean,
    val youtubeHomeReachable: Boolean,
    val youtubeApiReachable: Boolean,
    val reachableCount: Int,
    val tlsPeerVerifiedCount: Int
)

/**
 * Returns null when no candidate reached the googlevideo HTTP probe. Other successful control-plane
 * checks alone are not sufficient evidence for starting an automatic bypass profile.
 */
internal fun selectAutomaticYouTubeProfile(
    results: List<YouTubeProfileProbeSummary>
): YouTubeProfileProbeSummary? {
    var best: YouTubeProfileProbeSummary? = null
    results.forEach { candidate ->
        if (!candidate.googleVideoReachable) return@forEach
        val current = best
        if (current == null || candidate.isBetterThan(current)) best = candidate
    }
    return best
}

private fun YouTubeProfileProbeSummary.isBetterThan(other: YouTubeProfileProbeSummary): Boolean {
    if (youtubeHomeReachable != other.youtubeHomeReachable) return youtubeHomeReachable
    if (youtubeApiReachable != other.youtubeApiReachable) return youtubeApiReachable
    if (reachableCount != other.reachableCount) return reachableCount > other.reachableCount
    return tlsPeerVerifiedCount > other.tlsPeerVerifiedCount
}
