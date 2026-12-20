package com.framelock.app.ghost

import org.junit.Assert.*
import org.junit.Test

class GhostTemplateTest {
    @Test fun shotTemplatesHaveExpectedSlots() {
        assertEquals(.4f,slotsFor("close_up").single().faceHeight,1e-5f)
        val pair=slotsFor("two_shot")
        assertEquals(listOf("A","B"),pair.map { it.role })
        assertTrue(pair[0].cx<pair[1].cx)
        assertTrue(slotsFor("over_the_shoulder").first().rearView)
        assertTrue(slotsFor("rear_view").single().rearView)
        assertTrue(slotsFor("pan").isEmpty())
    }

    @Test fun noGreenWithoutFreshYawOrForRearView() {
        val slot=slotsFor("close_up").single()
        val face=LiveFace(slot.cx,slot.cy,slot.faceHeight,slot.yawDeg)
        assertTrue(canMatch(face,slot,9f/16,false))
        assertFalse(canMatch(face.copy(yawDeg=null),slot,9f/16,false))
        assertFalse(canMatch(null,slot,9f/16,false))
        assertFalse(canMatch(face,slot.copy(rearView=true),9f/16,false))
        assertEquals("too close, step back",instruction(face.copy(faceHeight=.75f),slot,9f/16))
    }

    @Test fun placementMaintainsBitmapAspectAndFaceAnchor() {
        val slot=slotsFor("close_up").single()
        val placement=ghostPlacement(slot,1000f,1800f,300,500,.4f,.3f,150f)!!
        val width=placement.right-placement.left
        val height=placement.bottom-placement.top
        assertEquals(300f/500,width/height,1e-5f)
        assertEquals(slot.cx*1000,placement.left+width*.4f,1e-3f)
        assertEquals(slot.cy*1800,placement.top+height*.3f,1e-3f)
        assertNull(ghostPlacement(slot,1000f,1800f,300,500,.4f,.3f,0f))
    }

    @Test fun tapAndTrackingRejectAmbiguousFaces() {
        val a=FaceBox(.15f,.25f,.35f,.5f,0f)
        val b=FaceBox(.65f,.25f,.85f,.5f,0f)
        assertEquals(0,tapFace(listOf(a,b),.25f,.35f))
        assertNull(tapFace(listOf(a,a),.25f,.35f))
        assertEquals(listOf(1,0),assignFaces(listOf(a.face,b.face),listOf(b,a),1f))
        assertEquals(listOf(null,null),assignFaces(listOf(a.face,a.face),listOf(a),1f))
        assertEquals(listOf(null),assignFaces(listOf(null),listOf(a),1f))
    }

    @Test fun cropAndThermalGateDoNotInventBodyEvidence() {
        val face=FaceBox(.4f,.2f,.6f,.4f,0f)
        assertNotNull(faceCrop(face,9f/16,false))
        assertNull(faceCrop(face,9f/16,true))
        val full=CropBox(.2f,.1f,.8f,.96f)
        assertEquals(full,faceCrop(face,9f/16,true,full))
        assertEquals(200L,ghostIntervalMs(0))
        assertEquals(400L,ghostIntervalMs(2))
        assertNull(ghostIntervalMs(4))
    }
}
