package com.framelock.app.ar

import com.framelock.core.model.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Test

class PoseMathTest {
    private val halfRoot = sqrt(0.5f)
    private val tolerance = 1e-6

    @Test fun compassDirections() {
        fun yaw(y: Float, w: Float): Double {
            val angles = cameraAngles(floatArrayOf(0f, y, 0f, w), 0.0)
            assertEquals(0.0, angles.pitchRad, tolerance)
            return angles.yawRad
        }
        assertEquals(0.0, yaw(0f, 1f), tolerance) // -Z
        assertEquals(PI / 2, yaw(-halfRoot, halfRoot), tolerance) // +X
        assertEquals(PI, abs(yaw(1f, 0f)), tolerance) // +Z
        assertEquals(-PI / 2, yaw(halfRoot, halfRoot), tolerance) // -X
    }

    @Test fun tiltingUpAndDownPreservesHeading() {
        for (sign in listOf(1f, -1f)) {
            val angles = cameraAngles(floatArrayOf(sign * 0.5f, 0f, 0f, sqrt(0.75f)), 0.0)
            assertEquals(sign * PI / 3, angles.pitchRad, tolerance)
            assertEquals(0.0, angles.yawRad, tolerance)
        }
    }

    @Test fun verticalTiltKeepsLastYaw() {
        for (sign in listOf(1f, -1f)) {
            val angles = cameraAngles(floatArrayOf(sign * halfRoot, 0f, 0f, halfRoot), 1.2)
            assertEquals(sign * PI / 2, angles.pitchRad, tolerance)
            assertEquals(1.2, angles.yawRad, tolerance)
        }
    }

    @Test fun groundPlaneDropsHeightAndKeepsSignedZ() {
        assertEquals(Vec2(2.0, -3.0), groundPlane(floatArrayOf(2f, 9f, -3f)))
    }
}
