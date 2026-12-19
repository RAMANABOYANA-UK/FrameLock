package com.framelock.app.ar

import com.framelock.core.model.MotionSample
import kotlin.math.sqrt

/**
 * SensorEvent timestamps use elapsed realtime in ns. AR frame times are also monotonic
 * ns but the origin may differ. Pair the first live frame with elapsedRealtimeNanos()
 * at frame delivery, then keep this offset until the camera source restarts. This
 * preserves gyro intervals but does not correct camera delivery latency.
 */
internal class MotionClock {
    private var offsetMs: Long? = null

    fun align(frameMs: Long, elapsedNs: Long) {
        if (frameMs > 0 && offsetMs == null) offsetMs = frameMs - elapsedNs / 1_000_000L
    }

    fun sample(timestampNs: Long, x: Float, y: Float, z: Float): MotionSample? {
        val offset = offsetMs ?: return null
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
        val magnitude = sqrt(x.toDouble() * x + y.toDouble() * y + z.toDouble() * z)
        return MotionSample(timestampNs / 1_000_000L + offset, magnitude)
    }

    fun reset() { offsetMs = null }
}
