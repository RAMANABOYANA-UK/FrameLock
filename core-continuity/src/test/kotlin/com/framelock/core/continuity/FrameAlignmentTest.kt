package com.framelock.core.continuity

import com.framelock.core.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FrameAlignmentTest {
    private fun camera(x: Double=0.0, z: Double=0.0, angle: Double=0.0, id:String="one") =
        SpatialCamera(id,listOf(x,0.0,z),listOf(0.0,sin(angle/2),0.0,cos(angle/2)),TrackingState.TRACKING)

    @Test fun sameSessionUsesCameraAxesAndWrapsRotation() {
        val live=camera(angle=PI/2)
        val error=spatialError(camera(z=-0.30,angle=PI/2),live)!!
        assertEquals(0.30,error.translation[0],1e-8)
        assertTrue(frameAlignment(error,null).instruction.contains("right"))
        val wrap=spatialError(camera(angle=-179*PI/180),camera(angle=179*PI/180))!!
        assertEquals(2.0,wrap.degrees,1e-8)
        assertEquals(0.0,spatialError(live.copy(quaternion=live.quaternion.map { -it }),live)!!.degrees,1e-8)
    }

    @Test fun rejectsUnrelatedOrInvalidTracking() {
        assertNull(spatialError(camera(id="other"),camera()))
        assertNull(spatialError(camera().copy(tracking=TrackingState.PAUSED),camera()))
        assertNull(spatialError(camera().copy(position=listOf(Double.NaN,0.0,0.0)),camera()))
        assertNull(frameAlignment(null,null).score)
    }

    @Test fun normalizesScoreAndRequiresStability() {
        val spatial=spatialError(camera(),camera())!!
        assertEquals(100,frameAlignment(spatial,null).score)
        val visual=VisualAlignment(0.0,0.0,1.0,0.0,20,20,0.4,0.0)
        assertEquals(100,frameAlignment(null,visual).score)
        assertEquals(100,frameAlignment(spatial,visual).score)
        val stability=AlignmentStability()
        val good=frameAlignment(spatial,visual)
        assertFalse(stability.update(good,100).withinTolerance)
        assertFalse(stability.update(good,699).withinTolerance)
        assertTrue(stability.update(good,700).withinTolerance)
        stability.update(frameAlignment(null,null),701)
        assertFalse(stability.update(good,800).withinTolerance)
    }

    @Test fun visualDisagreementPreventsAlignedAndWeakEvidenceDoesNotScore() {
        val v=VisualAlignment(0.25,0.0,1.0,0.0,25,20,0.5,0.01)
        assertFalse(frameAlignment(spatialError(camera(),camera()),v).withinTolerance)
        assertNull(frameAlignment(null,v.copy(inliers=5)).score)
        assertNull(frameAlignment(null,v.copy(coverage=0.01)).score)
    }
}
