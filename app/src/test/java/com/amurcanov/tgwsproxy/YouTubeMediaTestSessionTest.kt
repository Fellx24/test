package com.amurcanov.tgwsproxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeMediaTestSessionTest {
    @Test
    fun startStoresBaselineAndKeepsExistingActiveSession() {
        val session = YouTubeMediaTestSession()

        assertTrue(session.start(120L))
        assertFalse(session.start(900L))
        assertEquals(120L, session.state.value.baselineBytes)
        assertTrue(session.state.value.isActive)
    }

    @Test
    fun finishReturnsReceivedBytesAndClearsActiveBaseline() {
        val session = YouTubeMediaTestSession()
        session.start(40L)

        val result = session.finish(168L)
        assertEquals(128L, result?.receivedBytes)
        assertEquals(YouTubeMediaCheckResult.INSUFFICIENT_DATA, result?.classification)
        assertFalse(session.state.value.isActive)
        assertNull(session.state.value.baselineBytes)
        assertEquals(result, session.state.value.result)
        assertNull(session.finish(200L))
    }

    @Test
    fun finishReportsUnavailableWhenNativeSnapshotFails() {
        val session = YouTubeMediaTestSession()
        session.start(50L)

        val result = session.finish(null)

        assertEquals(YouTubeMediaCheckResult.COUNTER_UNAVAILABLE, result?.classification)
        assertNull(result?.receivedBytes)
        assertFalse(session.state.value.isActive)
    }

    @Test
    fun cancelClearsAnActiveTestAndItsResult() {
        val session = YouTubeMediaTestSession()
        session.start(50L)

        session.cancel()

        assertFalse(session.state.value.isActive)
        assertNull(session.state.value.baselineBytes)
        assertNull(session.state.value.result)
    }

    @Test
    fun resetReturnsSessionToInitialStateAfterAResult() {
        val session = YouTubeMediaTestSession()
        session.start(50L)
        session.finish(100L)

        session.reset()

        assertEquals(YouTubeMediaTestState(), session.state.value)
    }
}
