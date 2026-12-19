package com.framelock.app

import com.framelock.app.vision.*
import com.framelock.app.ar.gl.*
import com.framelock.core.model.ShotLibrary
import com.framelock.core.model.Vec2
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class VisualGuideTest {
    private val start=GuidePose(0.0,1.5,2.0,0.0,0.0)
    private val center=Vec2(0.0,0.0)

    @Test fun everyLibraryShotHasAnExplicitGuide() {
        val library=ShotLibrary.load()
        assertEquals(71,library.size)
        for(shot in library) assertNotEquals(shot.id,"fallback",guideFor(shot.id).motion)
        assertEquals(Shape.PORTRAIT,guideFor("medium").shape)
        assertEquals(Shape.DEMO,guideFor("drone_orbit").shape)
        assertEquals(Shape.PRODUCT,guideFor("macro").shape)
        assertEquals(Shape.BUILDING,guideFor("architecture").shape)
    }

    @Test fun quarterHalfAndFullSweepRemainContinuous() {
        for(sweep in listOf(PI/2,PI,2*PI)) {
            val travel=Travel()
            for(i in 0..48) {
                val a=i*sweep/48
                val p=start.copy(x=2*sin(a),z=2*cos(a),yaw=-a)
                val r=route("arc",start,p,center,null,sweep,travel.add(p,center,start))!!
                assertEquals(i/48.0,r.progress,1e-6)
                assertEquals(i==48,r.aligned)
            }
            travel.clear()
            assertTrue(travel.snapshot().isEmpty())
        }
        assertNull(route("arc",start,start,null))
    }

    @Test fun rotationDollyAndTruck() {
        assertTrue(route("dolly_in",start,start.copy(x=.25),center)!!.deviating)
        assertTrue(route("pan",start,start.forward(.5),center)!!.deviating)
        assertEquals(1.0,route("truck",start,start,center)!!.goal.x,1e-6)
        assertTrue(route("tilt",start,start,center)!!.path.last().y>start.y)
    }

    @Test fun centeredCropRotationAndMirror() {
        assertEquals(Mark(.75f,.125f),previewMark(.25f,.25f,1.5f,1f,90,false))
        assertEquals(Mark(.25f,.125f),previewMark(.25f,.25f,1.5f,1f,90,true))
        assertEquals(Mark(.25f,.75f),previewMark(.25f,.25f,1f,1f,270,false))
        assertEquals(Mark(.75f,.75f),previewMark(.25f,.25f,1f,1f,180,false))
        assertEquals(Mark(.5f,.5f),previewMark(.5f,.5f,1f,1.7f,0,true))
    }

    @Test fun histogramAndMappedClippingUseObservedPixels() {
        val im=GrayAnalysisImage(2,2,byteArrayOf(0,0,-1,-1))
        val a=scope("rear",1,im,1f,90,false,null)
        assertEquals(3456,a.histogram.first())
        assertEquals(3456,a.histogram.last())
        assertEquals(255,a.image.pixels.first().toInt() and 255)
        assertEquals(0,scope("front",2,im,1f,90,true,null).image.pixels.first().toInt())
    }

    @Test fun patchMovesAndRejectsBlankOrLostTexture() {
        val tracker=Patch()
        val im=GrayAnalysisImage(72,96,kotlin.random.Random(12).nextBytes(72*96))
        val blank=im.copy(pixels=ByteArray(72*96))
        assertFalse(tracker.select(blank,Mark(.5f,.5f)))
        assertTrue(tracker.select(im,Mark(.5f,.5f)))
        val shifted=im.copy(pixels=ByteArray(72*96){ im.pixels[max(0,it-3)] })
        assertTrue(tracker.follow(shifted)!!.x>.53f)
        assertNull(tracker.follow(blank))
        assertNull(tracker.follow(im))
    }

    @Test fun evidenceAndHysteresis() {
        assertEquals(Alignment.UNKNOWN,readiness(emptyList()))
        assertEquals(Alignment.UNKNOWN,readiness(listOf(alignment(null),alignment(.02f))))
        assertEquals(Alignment.MATCH,alignment(.06f,true))
        assertEquals(Alignment.ADJUST,alignment(.06f,false))
        assertEquals(Alignment.UNKNOWN,alignment(Float.NaN))
    }

    @Test fun recorderAndStillAreIndependentOfPreviewDrawing() {
        assertEquals(listOf("texture","jpeg","analysis"),cleanOutputs("texture","encoder","jpeg","analysis",false))
        assertEquals(listOf("texture","encoder"),cleanOutputs("texture","encoder","jpeg",null,true))
    }
}
