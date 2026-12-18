package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import kotlin.math.*

/** Two tracked samples describe a segment, not the success of an entire shot. */
data class SensorInput(
    val current: CameraPose?,
    val start: CameraPose? = null,
    val actors: ActorSetup? = null,
    val legalSide: LegalSide? = null,
    val pivot: Vec2? = null,
    // Legacy replay samples have zero defaults, which are not evidence of measured values.
    val hasPitch: Boolean = false,
    val hasHeight: Boolean = false
)

sealed interface SensorReading {
    data class Metres(val value: Double) : SensorReading
    data class Radians(val value: Double) : SensorReading
    data object UNVERIFIED : SensorReading
}

/** Sensor measurements only. A reading does not imply a pass or a fail. */
object LiveRuleRegistry {
    private val rules: Map<String, (SensorInput, CameraPose) -> SensorReading> = mapOf(
        "line" to { input, pose ->
            val actors = input.actors
            val side = input.legalSide
            metres(if (actors != null && side != null)
                ActionLine.signedDistanceToLegalSide(actors, pose.position, side) else null)
        },
        "pitch" to { input, pose -> radians(pose.pitchRad.takeIf { input.hasPitch }) },
        "drift" to segment { _, a, b -> metres(hypot(b.x - a.x, b.z - a.z)) },
        "pan" to segment { _, a, b -> radians(wrap(b.yawRad - a.yawRad)) },
        "tilt" to segment { input, a, b -> radians((b.pitchRad - a.pitchRad).takeIf { input.hasPitch }) },
        "pedestal" to segment { input, a, b -> metres((b.heightM - a.heightM).takeIf { input.hasHeight }) },
        "dolly" to segment { _, a, b ->
            metres((b.x - a.x) * sin(a.yawRad) - (b.z - a.z) * cos(a.yawRad))
        },
        "arc" to segment { input, a, b ->
            val center = input.pivot
            if (center == null || a.position == center || b.position == center) SensorReading.UNVERIFIED
            else radians(wrap(atan2(b.x - center.x, center.z - b.z) - atan2(a.x - center.x, center.z - a.z)))
        }
    )

    val ids: Set<String> get() = rules.keys

    fun measure(id: String, input: SensorInput): SensorReading {
        val pose = input.current ?: return SensorReading.UNVERIFIED
        if (pose.trackingState != TrackingState.TRACKING) return SensorReading.UNVERIFIED
        return rules[id]?.invoke(input, pose) ?: SensorReading.UNVERIFIED
    }

    private fun segment(
        read: (SensorInput, CameraPose, CameraPose) -> SensorReading
    ): (SensorInput, CameraPose) -> SensorReading = { input, pose ->
        val start = input.start
        if (start == null || start.trackingState != TrackingState.TRACKING || start.timestampMs >= pose.timestampMs)
            SensorReading.UNVERIFIED
        else read(input, start, pose)
    }

    private fun wrap(angle: Double) = atan2(sin(angle), cos(angle))
    private fun metres(value: Double?) =
        if (value != null && value.isFinite()) SensorReading.Metres(value) else SensorReading.UNVERIFIED
    private fun radians(value: Double?) =
        if (value != null && value.isFinite()) SensorReading.Radians(value) else SensorReading.UNVERIFIED
}
