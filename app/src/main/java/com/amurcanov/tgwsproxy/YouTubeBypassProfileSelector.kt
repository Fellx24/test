package com.amurcanov.tgwsproxy

/** Probe summary used to rank automatic candidates by successful HTTP/TLS checks across endpoints. */
internal data class YouTubeProfileProbeSummary(
    val profileId: Int,
    val successfulHttpCheckCount: Int,
    val tlsPeerVerifiedCount: Int
)

/** Returns null when every candidate failed to get an HTTP response from every endpoint. */
internal fun selectAutomaticYouTubeProfile(
    results: List<YouTubeProfileProbeSummary>
): YouTubeProfileProbeSummary? {
    var best: YouTubeProfileProbeSummary? = null
    results.forEach { candidate ->
        if (candidate.successfulHttpCheckCount <= 0) return@forEach
        val current = best
        if (current == null || candidate.isBetterThan(current)) best = candidate
    }
    return best
}

private fun YouTubeProfileProbeSummary.isBetterThan(other: YouTubeProfileProbeSummary): Boolean {
    if (successfulHttpCheckCount != other.successfulHttpCheckCount) {
        return successfulHttpCheckCount > other.successfulHttpCheckCount
    }
    return tlsPeerVerifiedCount > other.tlsPeerVerifiedCount
}
