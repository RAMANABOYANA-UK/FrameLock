package com.framelock.app.ar

import com.framelock.core.model.Vec2
import kotlin.math.atan2
import kotlin.math.hypot

internal data class CameraAngles(val yawRad: Double, val pitchRad: Double)

/** Drop height from a Y-up world translation [x, y, z] in meters. */
internal fun groundPlane(translation: FloatArray): Vec2 =
    Vec2(translation[0].toDouble(), translation[2].toDouble())

/**
 * Rotate local -Z by a unit quaternion in (x, y, z, w) order.
 * Yaw starts at -Z and increases toward +X. Pitch is positive upward.
 */
internal fun cameraAngles(rotation: FloatArray, lastYaw: Double): CameraAngles {
    val x = rotation[0].toDouble()
    val y = rotation[1].toDouble()
    val z = rotation[2].toDouble()
    val w = rotation[3].toDouble()

    val forwardX = -2 * (x * z + w * y)
    val forwardY = 2 * (w * x - y * z)
    val forwardZ = 2 * (x * x + y * y) - 1
    val horizontal = hypot(forwardX, forwardZ)
    // Heading is undefined when looking straight up or down.
    val yaw = if (horizontal > 1e-6) atan2(forwardX, -forwardZ) else lastYaw
    return CameraAngles(yaw, atan2(forwardY, horizontal))
}
