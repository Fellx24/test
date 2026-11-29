package com.amurcanov.tgwsproxy

internal enum class YouTubeMediaCheckResult {
    NO_BYTES_SEEN,
    INSUFFICIENT_DATA,
    GOOGLEVIDEO_TCP_TRAFFIC_SEEN,
    COUNTER_UNAVAILABLE
}

internal data class YouTubeMediaTestResult(
    val receivedBytes: Long?,
    val classification: YouTubeMediaCheckResult
)

internal object YouTubeMediaProbe {
    const val MIN_MEDIA_BYTES = 128L * 1024L

    fun receivedBytes(startBytes: Long, currentBytes: Long): Long =
        (currentBytes - startBytes).coerceAtLeast(0L)

    fun classify(receivedBytes: Long): YouTubeMediaCheckResult =
        when {
            receivedBytes <= 0L -> YouTubeMediaCheckResult.NO_BYTES_SEEN
            receivedBytes < MIN_MEDIA_BYTES -> YouTubeMediaCheckResult.INSUFFICIENT_DATA
            else -> YouTubeMediaCheckResult.GOOGLEVIDEO_TCP_TRAFFIC_SEEN
        }

    fun sampleBytes(readNativeCounter: () -> Long): Long? =
        runCatching(readNativeCounter).getOrNull()?.coerceAtLeast(0L)

    fun result(receivedBytes: Long?): YouTubeMediaTestResult =
        if (receivedBytes == null) {
            YouTubeMediaTestResult(null, YouTubeMediaCheckResult.COUNTER_UNAVAILABLE)
        } else {
            YouTubeMediaTestResult(receivedBytes, classify(receivedBytes))
        }
}
