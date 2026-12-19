package com.framelock.app

import com.framelock.app.ar.gl.*
import org.junit.Assert.*
import org.junit.Test

class ImmersiveGeometryTest {
    @Test fun corridorFollowsOpticalCenterAtConstantRadius() {
        val path = listOf(GuidePose(0.0,1.2,0.0,0.0,0.0),GuidePose(0.0,1.2,-1.0,0.0,0.0))
        val rings = movementTunnel(path)
        assertTrue(rings.size > 2)
        for (ring in rings) {
            val center = Vector3(0.0,1.2,-ring.fraction)
            ring.points.forEach { assertEquals(.25,(it-center).length(),1e-8) }
        }
        assertEquals(1.0,rings.last().fraction,0.0)
    }

    @Test fun rotationInPlaceHasNoWalkingTunnel() {
        val start = GuidePose(0.0,1.2,0.0,0.0,0.0)
        val planned = route("pan",start,start,null)!!
        assertTrue(movementTunnel(planned.opticalPath).isEmpty())
    }

    @Test fun dominantCorrectionPrioritizesPositionThenRotation() {
        assertEquals(DockAxis.HEIGHT,dominantDockAxis(DockError(Vector3(.03,.18,.05),.4,false,yawRad=.4)))
        assertEquals(DockAxis.ROLL,dominantDockAxis(DockError(Vector3(.01,.01,.01),.3,false,rollRad=.3)))
        assertEquals(DockAxis.CENTER,dominantDockAxis(DockError(Vector3(0.0,0.0,0.0),0.0,false)))
    }
}
