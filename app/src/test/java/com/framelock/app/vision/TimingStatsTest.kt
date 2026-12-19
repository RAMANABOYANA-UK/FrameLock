package com.framelock.app.vision

import org.junit.Assert.assertEquals
import org.junit.Test

class TimingStatsTest {
    @Test fun oddUnsorted() {
        assertEquals(TimingStats(2.0, 9.0), timingStats(listOf(9_000_000, 1_000_000, 2_000_000)))
    }

    @Test fun evenMedianAndNearestRankExcludeOneOutlierInTwenty() {
        assertEquals(TimingStats(10.5, 19.0), timingStats((20L downTo 1).map { it * 1_000_000 }))
    }

    @Test fun singletonPreservesSubMillisecondPrecision() {
        assertEquals(TimingStats(0.125, 0.125), timingStats(listOf(125_000)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun noSamplesCannotBeReportedAsZero() { timingStats(emptyList()) }
}
