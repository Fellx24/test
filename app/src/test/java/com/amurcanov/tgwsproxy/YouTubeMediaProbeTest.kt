package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeMediaProbeTest {
    @Test
    fun receivedBytesNeverGoesNegativeAfterCounterReset() {
        assertEquals(0L, YouTubeMediaProbe.receivedBytes(500L, 100L))
    }

    @Test
    fun countsTheIncreaseSinceTheVideoTestStarted() {
        assertEquals(128L, YouTubeMediaProbe.receivedBytes(40L, 168L))
    }

    @Test
    fun classifiesZeroAsNoTrafficAndSmallPositiveCountsAsInconclusive() {
        assertEquals(
            YouTubeMediaCheckResult.NO_BYTES_SEEN,
            YouTubeMediaProbe.classify(0L)
        )
        assertEquals(
            YouTubeMediaCheckResult.INSUFFICIENT_DATA,
            YouTubeMediaProbe.classify(1L)
        )
        assertEquals(
            YouTubeMediaCheckResult.INSUFFICIENT_DATA,
            YouTubeMediaProbe.classify(YouTubeMediaProbe.MIN_MEDIA_BYTES - 1)
        )
    }

    @Test
    fun classifiesThresholdAsObservedGooglevideoTcpTraffic() {
        assertEquals(
            YouTubeMediaCheckResult.GOOGLEVIDEO_TCP_TRAFFIC_SEEN,
            YouTubeMediaProbe.classify(YouTubeMediaProbe.MIN_MEDIA_BYTES)
        )
    }

    @Test
    fun usesAtomicNativeSampleAndReportsUnavailableOnFailure() {
        var samples = 0
        assertEquals(120L, YouTubeMediaProbe.sampleBytes {
            samples++
            120L
        })
        assertEquals(1, samples)
        assertNull(YouTubeMediaProbe.sampleBytes { error("native unavailable") })
        assertEquals(0L, YouTubeMediaProbe.sampleBytes { -4L })
    }

    @Test
    fun missingCounterSampleHasAnExplicitUnavailableResult() {
        val result = YouTubeMediaProbe.result(null)

        assertNull(result.receivedBytes)
        assertEquals(YouTubeMediaCheckResult.COUNTER_UNAVAILABLE, result.classification)
    }
}
