package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState as ArTracking
import kotlin.math.atan2
import kotlin.math.hypot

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
            // Camera forward is local -Z. Negate the world-space Z basis to get forward.
            val back = pose.zAxis
            val fx = -back[0].toDouble()
            val fz = -back[2].toDouble()
            // Heading is undefined when looking straight up or down.
            if (hypot(fx, fz) > 1e-6) lastYaw = atan2(fx, -fz)
        }
        return CameraPose(
            frame.timestamp / 1_000_000L, pose.tx().toDouble(), pose.tz().toDouble(),
            lastYaw, state
        )
    }
}
