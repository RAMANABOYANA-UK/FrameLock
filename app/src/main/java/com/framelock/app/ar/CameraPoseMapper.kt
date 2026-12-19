package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState as ArTracking
import com.framelock.app.ar.gl.*

/** Display-oriented camera-to-world transform matches ARCore's OpenGL view/projection convention. */
internal fun Frame.measuredPose6(epoch:String):Pose6? {
    if(camera.trackingState!=ArTracking.TRACKING || timestamp<=0) return null
    val pose=camera.displayOrientedPose
    val q=pose.rotationQuaternion
    return Pose6(Vector3(pose.tx().toDouble(),pose.ty().toDouble(),pose.tz().toDouble()),
        Quaternion(q[0].toDouble(),q[1].toDouble(),q[2].toDouble(),q[3].toDouble()).normalized(),
        timestamp,epoch,source=PoseOrigin.ARCORE)
}

internal fun Frame.imageCalibration():Calibration? = runCatching {
    val intrinsics=camera.imageIntrinsics
    val focal=intrinsics.focalLength
    val center=intrinsics.principalPoint
    val dimensions=intrinsics.imageDimensions
    Calibration(focal[0].toDouble(),focal[1].toDouble(),center[0].toDouble(),center[1].toDouble(),
        dimensions[0],dimensions[1])
}.getOrNull()

internal class CameraPoseMapper {
    private var angles = CameraAngles(0.0, 0.0)

    fun fromFrame(frame: Frame): CameraPose {
        val camera = frame.camera
        val pose = camera.pose
        val state = when (camera.trackingState) {
            ArTracking.TRACKING -> TrackingState.TRACKING
            ArTracking.PAUSED -> TrackingState.PAUSED
            else -> TrackingState.LOST
        }
        if (state == TrackingState.TRACKING) {
            angles = cameraAngles(pose.rotationQuaternion, angles.yawRad)
        }
        val translation = pose.translation
        val position = groundPlane(translation)
        return CameraPose(
            frame.timestamp / 1_000_000L, position.x, position.z,
            angles.yawRad, state, pitchRad = angles.pitchRad, heightM = translation[1].toDouble()
        )
    }
}
