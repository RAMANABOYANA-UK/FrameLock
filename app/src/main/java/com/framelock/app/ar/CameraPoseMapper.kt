package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState as ArTracking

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
