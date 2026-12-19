package com.framelock.app

import com.framelock.app.ar.gl.*
import com.framelock.app.vision.Mark
import com.framelock.app.vision.imageToView
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class SpatialPoseTest {
    private val origin=Vector3(0.0,0.0,0.0)
    private val identity=Pose6(origin,Quaternion.IDENTITY)
    private fun near(a:Vector3,b:Vector3) = assertTrue((a-b).length()<1e-6)

    @Test fun coordinateFrameIsRightHandedAndRejectsVerticalAxis() {
        val frame=SceneBasis.fromActors(origin,Vector3(2.0,1.0,0.0))!!
        near(frame.right.cross(frame.up),frame.back)
        near(frame.world(frame.local(Vector3(3.0,2.0,-1.0))),Vector3(3.0,2.0,-1.0))
        assertNull(SceneBasis.fromActors(origin,Vector3(0.0,1.0,0.0)))
    }
    @Test fun quaternionYawPitchRollAndRelativePose() {
        val yaw=Quaternion.camera(PI/2,0.0)
        near(yaw.rotate(Vector3(0.0,0.0,-1.0)),Vector3(1.0,0.0,0.0))
        near(Quaternion.camera(0.0,PI/2).rotate(Vector3(0.0,0.0,-1.0)),Vector3(0.0,1.0,0.0))
        val target=Pose6(Vector3(1.0,2.0,3.0),yaw)
        val offset=Vector3(.2,.3,.4)
        near(target.relative(target.copy(position=target.world(offset))).position,offset)
        assertEquals(.4,(yaw.inverse()*yaw*Quaternion.camera(0.0,0.0,.4)).angle(),1e-6)
    }
    @Test fun projectionAndUnprojectionRoundTrip() {
        val k=Calibration(500.0,480.0,321.0,240.0,640,480)
        val p=Vector3(.3,.1,-2.0)
        val uv=k.project(p)!!
        near(k.unproject(uv.first,uv.second,2.0)!!,p)
        assertNull(k.project(Vector3(0.0,0.0,.1)))
        assertEquals(2*atan(.5),k.verticalFov(),1e-6)
    }
    @Test fun positionAndAngleNeverCertifyUnknownAccuracy() {
        assertFalse(dockError(identity,identity)!!.verified)
        assertNull(dockError(identity,identity.copy(frame="other")))
        assertNull(dockError(identity,identity.copy(tracked=false)))
        assertTrue(dockError(identity,identity.copy(uncertaintyM=.01,uncertaintyRad=.001))!!.verified)
        assertFalse(dockError(identity,identity.copy(uncertaintyM=.2,uncertaintyRad=.001))!!.verified)
        assertEquals(RigReadiness.EVIDENCE_MISSING,rigReadiness(dockError(identity,identity),true,null))
        assertEquals(RigReadiness.TRACKING_DEGRADED,rigReadiness(null,true,null))
        assertEquals(PrecisionProfile.SPATIAL,precisionProfile(true,true,false,true))
        assertEquals(PrecisionProfile.ORIENTATION,precisionProfile(false,true,true,true))
    }
    @Test fun splinePacingAndCrossTrack() {
        val finish=identity.copy(position=Vector3(3.0,0.0,0.0))
        val path=CinematicPath.bezier(identity,Vector3(.1,0.0,0.0),Vector3(.2,0.0,0.0),finish)
        assertEquals(3.0,path.length,1e-6)
        assertEquals(10.0,path.duration(.3),1e-6)
        assertEquals(1.5,path.timed(5.0,10.0,Pacing.CONSTANT).position.x,1e-6)
        val (along,error)=path.nearest(Vector3(1.5,1.0,0.0))
        assertEquals(1.5,along,1e-5)
        assertEquals(1.0,error,1e-5)
    }
    @Test fun boundedGyroPredictionAndLookAt() {
        val pose=identity.copy(timestampNs=100_000_000)
        val rate=Vector3(0.0,1.0,0.0)
        assertEquals(.02,predictRotation(pose,rate,pose.timestampNs,120_000_000)!!.angle(),1e-6)
        assertNull(predictRotation(pose,rate,pose.timestampNs,140_000_000))
        near(lookAt(origin,Vector3(1.0,1.0,-1.0))!!.rotate(Vector3(0.0,0.0,-1.0)),
            Vector3(1.0,1.0,-1.0).unit()!!)
    }
    @Test fun faceCoordinatesUseDisplayCropAndInverseImageRotation() {
        val crop=floatArrayOf(-.2f,0f,1.2f,0f,-.2f,1f)
        val result=imageToView(Mark(.25f,.5f),90,crop)!!
        assertEquals(.5f,result.x,1e-6f)
        assertEquals(.75f,result.y,1e-6f)
        assertNull(imageToView(Mark(0f,.5f),0,crop))
    }
    @Test fun virtualCollarUsesActiveProjectionAndCameraOrientation() {
        val projection=FloatArray(16).apply { this[0]=2f; this[5]=1f }
        val segments=dockGeometry(identity,projection)
        assertTrue(segments.isNotEmpty())
        val first=segments.first()
        assertEquals(-.2,first.a.z,1e-6)
        assertEquals(.11,(first.b-first.a).length(),1e-6)
        val rotated=dockGeometry(identity.copy(rotation=Quaternion.camera(PI/2,0.0)),projection)
        near(rotated.first().a,Quaternion.camera(PI/2,0.0).rotate(first.a))
        val rolled=dockError(identity,identity.copy(rotation=Quaternion.camera(0.0,0.0,.2)))!!
        assertEquals(.2,rolled.rollRad,1e-6)
        assertEquals("Straighten your phone",rolled.correction())
    }
}
