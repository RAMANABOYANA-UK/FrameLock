package com.framelock.app

import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.ShotSize
import org.junit.Assert.*
import org.junit.Test

class FramingTipTest {
    private val sample = FrameVisionObservation(0, true, 0.0, 0.3, 0.5, 0.5)

    @Test fun missingOrAmbiguousFace() {
        assertEquals("Show one clear face", framingTip(ShotSize.MEDIUM, sample.copy(faceDetected = false)))
    }

    @Test fun sameFaceDifferentShots() {
        assertTrue(framingTip(ShotSize.WIDE, sample).contains("Widen"))
        assertEquals("Face in frame", framingTip(ShotSize.MEDIUM, sample))
        assertTrue(framingTip(ShotSize.CLOSE_UP, sample.copy(faceHeightRatio = 0.2)).contains("tighter"))
    }

    @Test fun frameEdges() {
        for (face in listOf(sample.copy(faceCenterX = 0.1), sample.copy(faceCenterY = 0.9))) {
            assertTrue(framingTip(ShotSize.MEDIUM, face).contains("Recenter"))
        }
    }
}
