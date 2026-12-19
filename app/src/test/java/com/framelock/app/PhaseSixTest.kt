package com.framelock.app

import com.framelock.app.ar.gl.*
import com.framelock.app.capture.*
import com.framelock.app.vision.*
import com.framelock.core.model.Vec2
import org.junit.Assert.*
import org.junit.Test
import com.framelock.app.ui.Composition
import com.framelock.app.ui.pointAdvice
import kotlin.math.*

class PhaseSixTest {
    private val start = GuidePose(0.0,1.4,2.0,0.0,0.0)
    private val subject = Vec2(0.0,0.0)
    private fun guide(id: String, pose: GuidePose=start) = requireNotNull(route(id,start,pose,subject))

    @Test fun dollyProgressAndAxes() {
        assertEquals(1.0,guide("dolly_in").goal.z,1e-6)
        assertEquals(3.0,guide("dolly_out").goal.z,1e-6)
        assertEquals(.5,guide("dolly_in",start.copy(z=1.5)).progress,1e-6)
        assertEquals(1.0,start.copy(yaw=PI/2).forward(1.0).x,1e-6)
        assertTrue(guide("dolly_in",start.copy(x=.5)).hint.contains("path"))
    }
    @Test fun arcNeedsSubjectAndMaintainsRadius() {
        assertNull(route("arc",start,start,null))
        assertNull(route("arc",start,start,Vec2(start.x,start.z)))
        val arc = guide("arc")
        arc.path.forEach { assertEquals(2.0,hypot(it.x,it.z),1e-6) }
        assertEquals(1.0,guide("arc",arc.goal).progress,1e-6)
        assertEquals("Ready to capture",guide("arc",arc.goal).hint)
    }
    @Test fun panIsRotationOnly() {
        assertEquals(.5,guide("pan",start.copy(yaw=PI/8)).progress,1e-6)
        assertTrue(guide("pan",start.copy(z=1.0)).hint.contains("starting"))
        assertEquals(.02,wrapAngle(-2*PI+.02),1e-6)
        assertEquals(1.0,guide("tilt",start.copy(pitch=PI/4)).progress,1e-6)
        assertEquals(.45,guide("pedestal").goal.y-start.y,1e-6)
    }
    @Test fun lensRequiresAccessibleEvidence() {
        assertNull(recommend(Profile.PORTRAIT,emptyList()))
        val normal = LensInfo("a",25.0,null,true)
        val portrait = LensInfo("b",56.0,2f,true)
        assertEquals(portrait,recommend(Profile.PORTRAIT,listOf(normal,portrait)))
        assertEquals(normal,recommend(Profile.LANDSCAPE,listOf(normal,portrait)))
        assertNull(recommend(Profile.MACRO,listOf(normal)))
    }
    @Test fun settingsRespectBounds() {
        assertNull(compensation(Profile.ACTION,null,null,null,null))
        assertEquals(-1,compensation(Profile.SILHOUETTE,.33,-1..2,.4,.2))
        assertEquals(1,compensation(Profile.PORTRAIT,.33,-3..3,.01,.12))
        assertEquals(24,preferredRate(Profile.DOLLY,listOf(30,24)))
        assertEquals(30,preferredRate(Profile.SPORTS,listOf(30,24)))
        assertEquals(15,preferredRate(Profile.PAN,listOf(15)))
        assertNull(preferredRate(Profile.PAN,emptyList()))
    }
    @Test fun lightSamplesRequireComparableEpochAndCamera() {
        val scout = LightScout()
        val sample = Observation(Appearance(.5,.5,0.0,0.0,0.0,.3,.2),start,"a",1,100.0,"room")
        assertNull(scout.best(LightIntent.SOFT))
        assertTrue(scout.add(sample))
        assertFalse(scout.add(sample.copy(time=2,epoch="new")))
        assertFalse(scout.add(sample.copy(time=2,camera="b")))
        assertFalse(scout.add(sample.copy(time=2,exposure=400.0)))
        assertTrue(scout.add(sample.copy(time=2,image=sample.image.copy(center=.12,background=.72))))
        assertEquals(1,scout.best(LightIntent.SILHOUETTE))
        assertEquals(0,scout.best(LightIntent.BALANCED))
    }
    @Test fun measuredCenterAndClipping() {
        val pixels = ByteArray(32*32) { if (it%32 in 10..22 && it/32 in 10..22) 0 else -1 }
        val image = requireNotNull(measure(GrayAnalysisImage(32,32,pixels)))
        assertTrue(image.highlights>.5 && image.background>image.center)
        assertNull(measure(GrayAnalysisImage(2,2,ByteArray(4))))
    }
    @Test fun oneShotRequiresContinuousFreshEvidence() {
        val auto = SmartCapture()
        assertFalse(auto.update(0,true))
        auto.arm(true)
        assertFalse(auto.update(200,true))
        assertFalse(auto.update(1100,true))
        assertFalse(auto.update(1300,false))
        for (t in 1500L..2300L step 200) assertFalse(auto.update(t,true))
        assertTrue(auto.update(2500,true))
        assertFalse(auto.update(2700,true))
    }
    @Test fun compositionUsesOnlyValidMarkedPoints() {
        assertNull(pointAdvice(Composition.CENTER,-.1f,.5f))
        assertNull(pointAdvice(Composition.LAYERS,.2f,.5f))
        assertTrue(pointAdvice(Composition.CENTER,.8f,.5f)!!.endsWith("left"))
        assertTrue(pointAdvice(Composition.THIRDS,.333f,.666f)!!.contains("near"))
        assertTrue(pointAdvice(Composition.GOLDEN_RATIO,.382f,.2f)!!.endsWith("lower"))
    }

    @Test fun pedestalAndBackwardRailsStayInFront() {
        for (id in listOf("pedestal","dolly_out","tracking")) {
            val r = guide(id)
            assertEquals(25,r.sightLine.size)
            assertTrue(r.sightLine.all { it.z < start.z })
        }
        assertEquals(.45,guide("pedestal").goal.y-start.y,1e-6)
    }

    @Test fun projectedGhostAndRecoveryRequireValidCoordinates() {
        val m = FloatArray(16).apply { this[11] = -1f; this[15] = 2f }
        assertTrue(start.forward(1.0).inFront(m))
        assertFalse(start.forward(-1.0).inFront(m))
        assertFalse(validLock("first","first",false))
        assertFalse(validLock("first","recovered",true))
        assertFalse(validLock(null,"recovered",true))
        assertTrue(validLock("recovered","recovered",true))
    }

    @Test fun scoutUsesRelativeExposureAndRejectsInvalidData() {
        val scout = LightScout()
        val a = Observation(Appearance(.48,.48,.05,.0,.0,.1,.1),start,"rear",1,100.0,"session")
        assertFalse(scout.add(a.copy(pose=null)))
        assertFalse(scout.add(a.copy(exposure=Double.NaN)))
        assertTrue(scout.add(a))
        assertTrue(scout.add(a.copy(time=2,exposure=144.0,image=a.image.copy(center=.624,background=.624,side=.06))))
        assertEquals(1,scout.best(LightIntent.BALANCED))
    }

    @Test fun cameraMetadataAndFocusGate() {
        val fixed = discoverLens("fixed",null,0f,0f,true,intArrayOf(0,5))
        assertNull(fixed.equivalent)
        assertNull(fixed.diopters)
        assertFalse(smartAvailable(true,true,fixed,0))
        val normal = discoverLens("rear",6f,4f,3f,true,intArrayOf(4))
        assertEquals(24.0,normal.equivalent!!,1e-6)
        assertTrue(smartAvailable(true,true,normal,0))
        assertFalse(smartAvailable(false,true,normal,0))
        assertFalse(smartAvailable(true,false,normal,0))
        assertFalse(smartAvailable(true,true,normal,2))
    }

    @Test fun guidanceAndHeat() {
        assertEquals("tracking",primaryCue(null,"tracking","movement"))
        assertTrue(thermalInterval(2)>thermalInterval(0))
        assertEquals(Long.MAX_VALUE,thermalInterval(4))
    }
}
