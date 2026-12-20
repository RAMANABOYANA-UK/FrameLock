package com.framelock.app

import com.framelock.app.ar.gl.*
import com.framelock.app.vision.*
import com.framelock.core.model.Vec2
import org.junit.Assert.*
import org.junit.Test

class ImmersiveGuidanceTest {
    private val start=GuidePose(0.0,1.3,0.0,0.0,0.0)
    private val path=CinematicPath(listOf(start.spatial(),start.forward(1.0).spatial()))
    private fun pose(t:Long, z:Double=0.0, tracked:Boolean=true)=
        start.spatial().copy(position=Vector3(0.0,1.3,z),timestampNs=t,tracked=tracked,source=PoseOrigin.ARCORE)

    @Test fun fixedAndSmoothUseFrameTimeAndEndAtSameTarget() {
        val fixed=GhostPacer()
        val smooth=GhostPacer()
        fun tick(p:GhostPacer,mode:PacerMode,t:Long)=p.update(path,pose(t),0.0,mode,4.0,.4)!!
        tick(fixed,PacerMode.FIXED,0)
        tick(smooth,PacerMode.EASED,0)
        for(i in 1L..4L) {
            tick(fixed,PacerMode.FIXED,i*250_000_000)
            tick(smooth,PacerMode.EASED,i*250_000_000)
        }
        assertEquals(.25,tick(fixed,PacerMode.FIXED,1_000_000_000).fraction,1e-8)
        assertEquals(.15625,tick(smooth,PacerMode.EASED,1_000_000_000).fraction,1e-8)
        for(i in 5L..16L) { tick(fixed,PacerMode.FIXED,i*250_000_000); tick(smooth,PacerMode.EASED,i*250_000_000) }
        assertEquals(1.0,tick(fixed,PacerMode.FIXED,4_000_000_000).fraction,1e-8)
        assertEquals(-1.0,tick(smooth,PacerMode.EASED,4_000_000_000).target.position.z,1e-8)
    }

    @Test fun trackingGapAndManualStepsCannotAdvanceAutomatically() {
        val pacer=GhostPacer()
        pacer.update(path,pose(0),0.0,PacerMode.FIXED,4.0,.4)
        assertNull(pacer.update(path,pose(100_000_000,tracked=false),0.0,PacerMode.FIXED,4.0,.4))
        assertEquals(0.0,pacer.update(path,pose(5_000_000_000),0.0,PacerMode.FIXED,4.0,.4)!!.fraction,0.0)
        pacer.reset()
        pacer.step()
        assertEquals(.1,pacer.update(path,pose(9_000_000_000),0.0,PacerMode.MANUAL,4.0,.4)!!.fraction,1e-8)
        assertEquals(.1,pacer.update(path,pose(9_250_000_000),0.0,PacerMode.MANUAL,4.0,.4)!!.fraction,1e-8)
    }

    @Test fun beginnerWaitsForUserAndResumes() {
        val pacer=GhostPacer()
        var result=pacer.update(path,pose(0),0.0,PacerMode.BEGINNER,4.0,.4)!!
        for(i in 1L..12L) result=pacer.update(path,pose(i*250_000_000),0.0,PacerMode.BEGINNER,4.0,.4)!!
        assertTrue(result.fraction in .12.. .20)
        val next=pacer.update(path,pose(3_250_000_000,-result.fraction),result.fraction,PacerMode.BEGINNER,4.0,.4)!!
        assertTrue(next.fraction>result.fraction)
    }

    @Test fun shorterPathsAndUnknownPrecisionUseAppropriateCorridors() {
        val short=route("truck",start,start,Vec2(0.0,-2.0),pathScale=.5)!!
        assertEquals(.5,short.goal.x,1e-8)
        assertTrue(corridorRadius(null,4.0,false)>corridorRadius(.01,1.0,true))
    }

    @Test fun gateReportsSpeedAndCrossTrackWithoutChangingMeasuredPose() {
        val pacer=GhostPacer()
        val far=pose(0).copy(position=Vector3(.9,1.3,0.0))
        val frame=pacer.update(path,far,0.0,PacerMode.FIXED,4.0,.3)!!
        assertEquals(PathAlignment.OFF_PATH,frame.alignment)
        assertEquals(.9,frame.crossTrackM,1e-8)
        assertEquals(.25,frame.desiredSpeedMps!!,1e-8)
        assertEquals(0.0,frame.target.position.x,0.0)
        assertEquals(.9,far.position.x,0.0)
    }

    @Test fun faceGeometryRequiresCompleteVisibleLandmarksAndChecksSize() {
        val identity=floatArrayOf(0f,0f,1f,0f,0f,1f)
        val points=List(468) { i -> Mark(.4f+(i%3)*.1f,.2f+(i%4)*.1f) }
        val geometry=subjectGeometry(points,0,identity)!!
        assertEquals(.3f,geometry.bounds.height,.0001f)
        assertNotNull(geometry.eyes)
        assertTrue(subjectAlignment(geometry.bounds,geometry.bounds)!!)
        assertEquals(false,subjectAlignment(geometry.bounds,SubjectRegion(.4f,.3f,.6f,.4f)))
        assertNull(subjectAlignment(null,geometry.bounds))
        assertNull(subjectGeometry(points.take(467),0,identity))
        assertNull(subjectGeometry(points.toMutableList().apply { this[0]=Mark(-.1f,.4f) },0,identity))
    }

    @Test fun bodyGeometryHidesLowConfidenceAndDoesNotVerifyClippedFullBody() {
        val identity=floatArrayOf(0f,0f,1f,0f,0f,1f)
        val points=List(33) { i -> VisibleLandmark(Mark(.3f+(i%2)*.3f,.1f+i*.02f),.95f,.95f) }
        val complete=bodyGeometry(points,0,identity)!!
        assertNotNull(complete.shoulders)
        assertNotNull(complete.fullBounds)
        val missingFoot=points.toMutableList().apply { this[31]=this[31].copy(visibility=.3f) }
        val partial=bodyGeometry(missingFoot,0,identity)!!
        assertNotNull(partial.shoulders)
        assertNull(partial.fullBounds)
        assertTrue(partial.segments.size<complete.segments.size)
        assertNull(bodyGeometry(points.map { it.copy(presence=.2f) },0,identity))
    }

    @Test fun camera2GeometryRejectsMismatchedStreamsAndMapsRotationAndMirror() {
        assertNull(camera2SubjectTransform(4f/3,16f/9,90,false))
        val transform=camera2SubjectTransform(4f/3,4f/3,90,true)!!
        val position=imageToView(Mark(.2f,.3f),90,transform)!!
        assertEquals(.8f,position.x,.0001f)
        assertEquals(.3f,position.y,.0001f)
    }

    @Test fun unsupportedNativeArchitectureCannotClaimLandmarkSupport() {
        assertTrue(supportsVisionArchitecture("aarch64"))
        assertTrue(supportsVisionArchitecture("armeabi-v7a"))
        assertTrue(supportsVisionArchitecture("x86"))
        assertFalse(supportsVisionArchitecture("x86_64"))
        assertFalse(supportsVisionArchitecture("unknown"))
    }

    @Test fun lightMarksRepresentObservedViewsOnlyAndKeepEpoch() {
        val scout=LightScout()
        val image=Appearance(.6,.5,.1,.02,.03,.1,.1)
        assertTrue(scout.add(Observation(image,start,"camera",1L,null,"epoch")))
        assertTrue(scout.add(Observation(image.copy(highlights=.4),start.forward(.4),"camera",2L,null,"epoch")))
        assertFalse(scout.add(Observation(image,start,"camera",3L,null,"other")))
        val marks=scout.spatialMarks("epoch",LightIntent.SOFT)
        assertEquals(2,marks.size)
        assertTrue(marks.first().preferred)
        assertTrue(marks.last().clipped)
        assertEquals(start.forward(.4),marks.last().pose)
        assertTrue(scout.spatialMarks("other",LightIntent.SOFT).isEmpty())
    }

    @Test fun lightingGridUsesObservedLumaAndRotatesTheRegions() {
        val image=GrayAnalysisImage(60,60,ByteArray(3600) { i -> if(i%60<30) 255.toByte() else 0 })
        val patches=lightGrid(image,90)
        assertEquals(36,patches.size)
        assertTrue(patches.filter { it.highlight }.all { it.center.y<.5f })
        assertTrue(patches.filter { it.shadow }.all { it.center.y>.5f })
        assertEquals(18,patches.count { it.highlight })
        assertTrue(measure(image,0)!!.leftMinusRight!!>0)
        assertTrue(measure(image,180)!!.leftMinusRight!!<0)
    }

    @Test fun readinessPrioritizesPoseAndDoesNotConfirmMissingEvidence() {
        val position=DockError(Vector3(.2,0.0,0.0),.4,false,yawRad=.4)
        val close=DockError(Vector3(0.0,0.0,0.0),0.0,false)
        assertEquals(VisualState.POSITION,visualCue(true,position,true,false).state)
        assertEquals(VisualState.FRAMING,visualCue(true,close,true,false).state)
        assertEquals(VisualState.EVIDENCE_MISSING,visualCue(true,close,true,null).state)
        assertEquals(VisualState.EVIDENCE_MISSING,visualCue(true,close,false,null).state)
        assertEquals(VisualState.READY,visualCue(true,close.copy(verified=true),false,null).state)
        val arbiter=GuidanceArbiter()
        val first=visualCue(true,position,true,false)
        val second=visualCue(true,close,true,false)
        assertEquals(first,arbiter.update(first,0))
        assertEquals(first,arbiter.update(second,100))
        assertEquals(second,arbiter.update(second,400))
        assertEquals(VisualState.TRACKING_UNAVAILABLE,arbiter.update(visualCue(false,null,false,null),401).state)
    }

    @Test fun everyLibraryShotHasARecipeAndPlacementStaysAtAnchor() {
        val recipes=com.framelock.core.model.ShotLibrary.load().associate { it.id to visualRecipe(it) }
        assertEquals(71,recipes.size)
        assertEquals(InstructionalSubject.GROUP,recipes.getValue("group").subject)
        assertEquals(InstructionalSubject.PRODUCT,recipes.getValue("macro").subject)
        assertTrue(recipes.getValue("low_angle").start.y<recipes.getValue("high_angle").start.y)
        assertFalse(recipes.getValue("drone_orbit").spatialInstruction)
        val anchor=FloorPoint(Vec2(2.0,3.0),.4f)
        val camera=Vector3(2.0,2.0,5.0)
        val standing=placementGeometry(anchor,PlacementShape.STANDING,camera)
        val seated=placementGeometry(anchor,PlacementShape.SEATED,camera)
        val product=placementGeometry(anchor,PlacementShape.PRODUCT,camera)
        assertTrue(standing.maxOf { maxOf(it.a.y,it.b.y) }>seated.maxOf { maxOf(it.a.y,it.b.y) })
        assertEquals(12,product.size)
        assertTrue(product.all { it.a.y>=.39 && it.b.y>=.39 })
    }
}
