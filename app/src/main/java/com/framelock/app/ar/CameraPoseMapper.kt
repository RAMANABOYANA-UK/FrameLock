package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState as ArTracking

internal class CameraPoseMapper {
    private var lastYaw = 0.0

    fun fromFrame(frame: Frame): CameraPose {
        val camera = frame.camera
        val pose = camera.pose
        val state = when (camera.trackingState) {
            ArTracking.TRACKING -> TrackingState.TRACKING
            ArTracking.PAUSED -> TrackingState.PAUSED
            else -> TrackingState.LOST
        }
        if (state == TrackingState.TRACKING) {
            lastYaw = cameraAngles(pose.rotationQuaternion, lastYaw).yawRad
        }
        val position = groundPlane(pose.translation)
        return CameraPose(
            frame.timestamp / 1_000_000L, position.x, position.z,
            lastYaw, state
        )
    }
}
