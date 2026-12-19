package com.framelock.app.capture

import com.framelock.core.continuity.DemoSceneProvider
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.Vec2
import org.junit.Assert.*
import org.junit.Test

class SceneEvidenceTest {
    @Test fun sceneReferenceRoundTrips() {
        val shot = DemoSceneProvider.cafeScene().shots.first()
        val reference = CaptureSceneContext("scene", shot, null, Vec2(1.0, 2.0), .3, .1, "demo")
        assertEquals(reference, CaptureSceneContext.decode(reference.encode()))
        assertNull(CaptureSceneContext.decode("invalid"))
    }

    @Test fun cutFaceEvidenceReportsMeasuredDifferencesAndMissingEvidence() {
        val first = FrameVisionObservation(0, true, 10.0, .25)
        val next = FrameVisionObservation(0, true, 30.0, .5)
        assertTrue(faceCutSuggestion(first, next).reason.contains("25 percentage points"))
        assertTrue(faceCutSuggestion(first, next).reason.contains("20 degrees"))
        assertTrue(faceCutSuggestion(first, next).reason.contains("Identity is unverified"))
        assertEquals("Face framing not verified", faceCutSuggestion(first, null).title)
    }
}
