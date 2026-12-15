package com.amurcanov.tgwsproxy

/** Probe summary used to rank automatic candidates by successful HTTP/TLS checks across endpoints. */
internal data class YouTubeProfileProbeSummary(
    val profileId: Int,
    val successfulHttpCheckCount: Int,
    val tlsPeerVerifiedCount: Int,
    val respondingHosts: Set<String>
)

// Bare HEAD requests may lack playback parameters or target a missing API route.
// These codes only establish transport availability, never successful playback.
internal fun acceptsYouTubeProbe(status: Int?): Boolean =
    status != null && (status in 200..399 || status == 400 || status == 404 || status == 405)

internal val requiredYouTubeHosts = setOf("redirector.googlevideo.com", "youtubei.googleapis.com")

internal fun automaticCandidates(skipped: Set<Int>): List<Int> =
    YouTubeBypassProfileCatalog.automaticProfileIds.filterNot { it in skipped }

internal fun YouTubeMediaCheckResult.canSkipProfile() =
    this == YouTubeMediaCheckResult.NO_BYTES_SEEN || this == YouTubeMediaCheckResult.INSUFFICIENT_DATA

internal fun selectAutomaticYouTubeProfile(
    results: List<YouTubeProfileProbeSummary>
): YouTubeProfileProbeSummary? {
    var best: YouTubeProfileProbeSummary? = null
    results.forEach { candidate ->
        if (!candidate.respondingHosts.containsAll(requiredYouTubeHosts)) return@forEach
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
