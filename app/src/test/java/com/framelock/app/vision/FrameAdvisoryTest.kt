package com.framelock.app.vision

import org.junit.Assert.*
import org.junit.Test

class FrameAdvisoryTest {
    private fun hint(y: Int?, focus: Int? = null) = frameAdvisory(CameraAnalysisFrame(
        0L, 16, 16, 0, null, null, null, null,
        y?.let { GrayAnalysisImage(16, 16, ByteArray(256) { y.toByte() }) },
        AnalysisCaptureMetadata(afState = focus)
    ))

    @Test fun missingOrNeutralGivesNoClaim() {
        assertNull(hint(null))
        assertNull(hint(128))
    }

    @Test fun unsignedBrightnessAndFocus() {
        assertEquals("Deep shadows · Try more light", hint(21))
        assertEquals("Bright highlights · Check exposure", hint(245))
        assertEquals("Focus did not lock · Try moving back", hint(125, 5))
    }
}
