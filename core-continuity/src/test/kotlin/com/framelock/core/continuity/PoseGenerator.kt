package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.*
import kotlin.random.Random

internal object PoseGenerator {
    private fun generate(noise: Double, pose: (Double) -> CameraPose): List<CameraPose> {
        val random = Random(42)
        fun jitter() = (random.nextDouble() * 2 - 1) * noise
        return (0..20).map { i ->
            val p = pose(i / 20.0)
            p.copy(timestampMs = i * 100L, x = p.x + jitter(), z = p.z + jitter())
        }
    }

    fun hold(x: Double = 0.0, z: Double = 1.0, pitch: Double = 0.0, noise: Double = 0.0) =
        generate(noise) { CameraPose(0, x, z, 0.0, pitchRad = pitch) }

    fun walk(x: Double, z: Double, yaw: Double = 0.0, noise: Double = 0.0) =
        generate(noise) { CameraPose(0, it * x, it * z, yaw) }

    fun pan(turn: Double, start: Double = 0.0, noise: Double = 0.0) = generate(noise) {
        val yaw = start + it * turn
        CameraPose(0, 0.0, 1.0, atan2(sin(yaw), cos(yaw)))
    }

    fun circle(center: Vec2, sweep: Double, noise: Double = 0.0) = generate(noise) {
        CameraPose(0, center.x + sin(it * sweep), center.z - cos(it * sweep), 0.0)
    }
}
