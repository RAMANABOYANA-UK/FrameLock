package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.*

object PathRule : ContinuityRule {
    const val MIN_SAMPLES = 10
    const val MIN_DURATION_MS = 1000L
    const val STATIC_LENGTH_M = 0.10
    const val STATIC_YAW_RAD = 0.05
    const val PAN_MIN_RAD = 0.26
    const val PAN_MAX_RAD_S = 1.05
    const val PAN_DRIFT_M = 0.30
    const val DOLLY_MIN_M = 0.50
    const val SIDE_LIMIT_M = 0.25
    const val CORRIDOR_M = 0.30
    const val ARC_RADIUS_VARIATION = 0.15
    const val ARC_MIN_RAD = 0.52
    // Steady means duration-weighted RMS deviation from mean signed speed <= 25% of its magnitude.
    const val ARC_SPEED_VARIATION = 0.25

    override val id = "path"
    internal val measurementIds = mapOf(
        Movement.STATIC to "drift", Movement.PAN to "pan",
        Movement.DOLLY_IN to "dolly", Movement.DOLLY_OUT to "dolly", Movement.ARC to "arc"
    )
    override fun applies(shot: ShotPlan) = shot.movement in measurementIds

    override fun evaluate(ctx: RuleContext): RuleResult {
        val p = ctx.tracked
        val duration = if (p.isEmpty()) 0L else p.last().timestampMs - p.first().timestampMs
        if (p.size < MIN_SAMPLES || duration < MIN_DURATION_MS ||
            p.zipWithNext().any { (a, b) -> b.timestampMs <= a.timestampMs } ||
            p.any { !it.x.isFinite() || !it.z.isFinite() || !it.yawRad.isFinite() })
            return result(ctx, null, "Got ${p.size} tracked samples over $duration ms. Need 10 valid samples in time order over at least 1000 ms.")
        return when (ctx.shot.movement) {
            Movement.STATIC, Movement.PAN -> rotation(ctx, p)
            Movement.DOLLY_IN, Movement.DOLLY_OUT -> dolly(ctx, p)
            Movement.ARC -> arc(ctx, p)
            else -> result(ctx, null, "No path check for shot ${ctx.shot.shotNumber}.")
        }
    }

    private fun rotation(ctx: RuleContext, p: List<CameraPose>): RuleResult {
        var yaw = 0.0
        var drift = 0.0
        var peak = 0.0
        var length = 0.0
        for ((a, b) in p.zipWithNext()) {
            val angle = LiveRuleRegistry.measure("pan", SensorInput(b, a)) as? SensorReading.Radians
                ?: return result(ctx, null, "Need 2 valid headings per turn.")
            yaw += angle.value
            drift = max(drift, abs(yaw))
            peak = max(peak, abs(angle.value) * 1000 / (b.timestampMs - a.timestampMs))
            length += a.position.distance(b.position)
        }
        if (ctx.shot.movement == Movement.STATIC) {
            val note = "Allow 0.10 m of travel and 0.05 rad of yaw drift."
            return result(ctx, length <= STATIC_LENGTH_M + EPS && drift <= STATIC_YAW_RAD + EPS,
                "Camera travelled ${length.f()} m and turned up to ${drift.f()} rad. $note", note)
        }
        val offset = p.maxOf { it.position.distance(p.first().position) }
        val note = "Turn at least 0.26 rad, keep speed within 1.05 rad/s and drift within 0.30 m."
        return result(ctx, abs(yaw) + EPS >= PAN_MIN_RAD && peak <= PAN_MAX_RAD_S + EPS && offset <= PAN_DRIFT_M + EPS,
            "Pan covered ${abs(yaw).f()} rad, peaked at ${peak.f()} rad/s and drifted ${offset.f()} m. $note", note)
    }

    private fun dolly(ctx: RuleContext, p: List<CameraPose>): RuleResult {
        val a = p.first()
        val travel = LiveRuleRegistry.measure("dolly", SensorInput(p.last(), a)) as? SensorReading.Metres
            ?: return result(ctx, null, "Need 2 valid camera positions for the dolly.")
        val forward = if (ctx.shot.movement == Movement.DOLLY_IN) travel.value else -travel.value
        val path = ctx.shot.plannedPath
        val limit = if (path == null) SIDE_LIMIT_M else CORRIDOR_M
        val deviation = if (path == null) {
            p.maxOf { abs((it.x - a.x) * cos(a.yawRad) + (it.z - a.z) * sin(a.yawRad)) }
        } else {
            val segments = path.zipWithNext().filter { (u, v) -> u != v }
            if (segments.isEmpty() || path.any { !it.x.isFinite() || !it.z.isFinite() })
                return result(ctx, null, "A planned path needs at least 2 distinct valid points.")
            p.maxOf { pose -> segments.minOf { (u, v) -> segmentDistance(pose.position, u, v) } }
        }
        val note = "Travel at least 0.50 m in the planned direction and stay within ${limit.f()} m of the path."
        return result(ctx, forward + EPS >= DOLLY_MIN_M && deviation <= limit + EPS,
            "Travel along the planned direction was ${forward.f()} m and path deviation reached ${deviation.f()} m. $note", note)
    }

    private fun segmentDistance(point: Vec2, a: Vec2, b: Vec2): Double {
        val x = b.x - a.x
        val z = b.z - a.z
        val t = (((point.x - a.x) * x + (point.z - a.z) * z) / (x * x + z * z)).coerceIn(0.0, 1.0)
        return point.distance(Vec2(a.x + t * x, a.z + t * z))
    }

    private fun arc(ctx: RuleContext, p: List<CameraPose>): RuleResult {
        val center = ctx.subjectPosition() ?: return result(ctx, null, "An arc needs 1 marked center.")
        val radii = p.map { it.position.distance(center) }
        if (radii.any { !it.isFinite() || it <= EPS }) return result(ctx, null, "An arc needs a radius above 0 m.")
        val variation = (radii.max() - radii.min()) / radii.average()
        var sweep = 0.0
        var squared = 0.0
        for ((a, b) in p.zipWithNext()) {
            val angle = LiveRuleRegistry.measure("arc", SensorInput(b, a, pivot = center)) as? SensorReading.Radians
                ?: return result(ctx, null, "Need 2 valid camera bearings per arc segment.")
            val seconds = (b.timestampMs - a.timestampMs) / 1000.0
            sweep += angle.value
            squared += angle.value * angle.value / seconds
        }
        val duration = (p.last().timestampMs - p.first().timestampMs) / 1000.0
        val speed = abs(sweep) / duration
        val deviation = sqrt(max(0.0, squared / duration - speed * speed))
        val note = "Sweep at least 0.52 rad with radius variation within 15% and speed variation within 25%."
        val steady = deviation <= speed * ARC_SPEED_VARIATION + EPS
        val speedText = if (speed <= EPS) "no net turn" else "${(100 * deviation / speed).f(1)}% speed variation"
        return result(ctx, variation <= ARC_RADIUS_VARIATION + EPS && abs(sweep) + EPS >= ARC_MIN_RAD && steady,
            "Arc swept ${abs(sweep).f()} rad with ${(variation * 100).f(1)}% radius variation and $speedText. $note", note)
    }
}
