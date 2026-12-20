package com.framelock.app.ghost

import com.framelock.app.ar.gl.*
import com.framelock.core.model.LegalSide
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class GhostAdvancedTest {
    @Test fun crossingUsesMotionAndClothingWithoutIdentity() {
        val red=listOf(1f,0f); val blue=listOf(0f,1f)
        val a=TrackState(LiveFace(.3f,.4f,.12f,0f),vx=.3f,time=1000,clothing=red)
        val b=TrackState(LiveFace(.7f,.4f,.12f,0f),vx=-.3f,time=1000,clothing=blue)
        val faces=listOf(FaceBox(.35f,.34f,.45f,.46f,0f,clothing=blue),FaceBox(.55f,.34f,.65f,.46f,0f,clothing=red))
        assertEquals(listOf(1,0),trackAssignment(listOf(a,b),faces,2000,1f))
        assertEquals(listOf(null,null),trackAssignment(listOf(a,b),faces,2600,1f))
        val same=listOf(a.copy(vx=0f,clothing=emptyList()),a.copy(vx=0f,clothing=emptyList()))
        assertEquals(listOf(null,null),trackAssignment(same,listOf(FaceBox(.25f,.34f,.35f,.46f,0f)),1000,1f))
    }
    @Test fun filterAndLockQualityRejectMissingEvidence() {
        val zeros=FloatArray(64)
        val ones=FloatArray(64){1f}
        assertTrue(refineAlpha(zeros,ones,zeros,8,8).all { it in .999f..1f })
        assertTrue(refineAlpha(zeros,zeros,zeros,8,8).all { it==0f })
        assertEquals(.6f,temporalMask(ones,zeros,.01f)[0],.0001f)
        assertEquals(1f,temporalMask(ones,zeros,.2f)[0],.0001f)
        val face=FaceBox(.3f,.3f,.5f,.5f,0f,HeadPose(0f,0f,0f),blink=.1f,jaw=.1f)
        assertNull(lockQuality(face,100.0,.01f))
        assertNotNull(lockQuality(face.copy(blink=.5f),100.0,.01f))
        assertNotNull(lockQuality(face,10.0,.01f))
        assertNotNull(lockQuality(face.copy(pose=null),100.0,.01f))
    }
    @Test fun similarityRecoversRotationScaleAndTranslation() {
        val source=listOf(GhostPoint(0f,0f),GhostPoint(1f,0f),GhostPoint(0f,1f),GhostPoint(1f,1f))
        val result=similarity(source,source.map { GhostPoint(-2*it.y+3,2*it.x+4) })!!
        assertEquals(2f,result.scale,.0001f)
        assertEquals((PI/2).toFloat(),result.angle,.0001f)
        assertEquals(0f,result.residual,.0001f)
        assertEquals(3f,result.translationX,.0001f)
        assertEquals(4f,result.translationY,.0001f)
        assertNull(similarity(List(3){GhostPoint(0f,0f)},List(3){GhostPoint(0f,0f)}))
        assertEquals(3f,medianError(listOf(5f,1f,4f,2f,3f))!!)
    }
    @Test fun headPoseFromColumnMajorRotationAndEuroFilter() {
        val yaw=PI/6; val pitch=PI/9
        val q=Quaternion.axis(Vector3(0.0,1.0,0.0),yaw)*Quaternion.axis(Vector3(1.0,0.0,0.0),pitch)
        val axes=listOf(Vector3(1.0,0.0,0.0),Vector3(0.0,1.0,0.0),Vector3(0.0,0.0,1.0))
        val matrix=FloatArray(16)
        axes.forEachIndexed { i,v -> val a=q.rotate(v); matrix[i*4]=a.x.toFloat(); matrix[i*4+1]=a.y.toFloat(); matrix[i*4+2]=a.z.toFloat() }
        matrix[15]=1f
        val angles=headPose(matrix)!!
        assertEquals(30f,angles.yaw,.001f)
        assertEquals(20f,angles.pitch,.001f)
        assertEquals(0f,angles.roll,.001f)
        val filtered=oneEuro(0f,0f,0f,.01f,.1f)
        assertTrue(filtered.value in 0f.. .01f)
    }
    @Test fun homographyAndTimestampGate() {
        val k=GhostIntrinsics(500.0,500.0,300.0,400.0)
        val identity=rotationHomography(k,Quaternion.IDENTITY,Quaternion.IDENTITY)
        assertArrayEquals(floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f),identity,.0001f)
        val turned=rotationHomography(k,Quaternion.IDENTITY,Quaternion.camera(PI/9,0.0))
        val mapped=warpLandmarks(listOf(GhostPoint(.3f,.4f)),turned,1000f).single()
        assertTrue(mapped.x<.3f)
        val history=GyroHistory()
        history.add(1_000_000L,0.0,1.0,0.0)
        history.add(21_000_000L,0.0,1.0,0.0)
        assertNotNull(history.at(11_000_000))
        assertNull(history.at(300_000_000))
        assertEquals(1.1,estimatedDistance(500.0,100.0)!!,.0001)
    }
    @Test fun billboardReprojectsAndMirrorsWithContinuity() {
        val projection=FloatArray(16).apply { this[0]=1f;this[5]=1f }
        val pose=Pose6(Vector3(0.0,0.0,0.0),Quaternion.IDENTITY,frame="a")
        val frame=GhostWorldFrame(pose,projection)
        val slot=slotsFor("two_shot")[0]
        val billboard=worldBillboard(frame,slot,100,200,.5f,.5f,60f)!!
        val first=projectBillboard(billboard,frame,1000,1000)!!
        val moved=projectBillboard(billboard,frame.copy(pose=pose.copy(position=Vector3(.1,0.0,0.0))),1000,1000)!!
        assertTrue(moved[0]<first[0])
        assertNull(projectBillboard(billboard,frame.copy(pose=pose.copy(frame="b")),1000,1000))
        val mirrored=mirroredSlots(slotsFor("two_shot"),LegalSide.LEFT)
        assertEquals(1-slot.cx,mirrored[0].cx,.0001f)
        assertEquals(-slot.yawDeg,mirrored[0].yawDeg,.0001f)
    }
}
