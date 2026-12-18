package com.framelock.app

import org.junit.Assert.assertEquals
import org.junit.Test

class AmbientLightTest {
    @Test fun validBlackAndJustBelowThresholdWarn() {
        assertEquals(AmbientLight.DARK, ambientLight(0f))
        assertEquals(AmbientLight.DARK, ambientLight(0.2499f))
    }

    @Test fun boundaryAndBrighterDoNotWarn() {
        assertEquals(AmbientLight.ABOVE_THRESHOLD, ambientLight(0.25f))
        assertEquals(AmbientLight.ABOVE_THRESHOLD, ambientLight(1f))
    }

    @Test fun missingAndInvalidReadingsAreUnknown() {
        for (value in listOf(null, Float.NaN, -0.01f, 1.01f, Float.POSITIVE_INFINITY)) {
            assertEquals(AmbientLight.UNAVAILABLE, ambientLight(value))
        }
    }
}
