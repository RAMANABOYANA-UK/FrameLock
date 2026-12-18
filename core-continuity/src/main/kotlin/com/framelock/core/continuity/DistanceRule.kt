package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.*

fun distanceForShotSize(subjectHeightM: Double, frameFraction: Double, verticalFovRad: Double): Double {
    require(subjectHeightM.isFinite() && subjectHeightM > 0 && frameFraction > 0 && frameFraction <= 1)
    require(verticalFovRad > 0 && verticalFovRad < PI)
    return subjectHeightM / (frameFraction * 2 * tan(verticalFovRad / 2))
}

/** Screen-centre depth in metres. Confidence is normalized to 0..1, or absent. */
data class MeasuredDistance(val metres: Double, val confidence: Double?) {
    internal val reliable get() = metres.isFinite() && metres > 0 &&
        confidence != null && confidence in DistanceRule.MIN_CONFIDENCE..1.0
}

// Reject unreliable samples before taking the median. Preserve an unverified reading
// when none qualify, so a take with weak depth cannot silently pass on poses.
internal fun List<MeasuredDistance>.takeDistance(): MeasuredDistance? {
    val usable = filter { it.reliable }
    val median = usable.map { it.metres }.median() ?: return firstOrNull()
    return MeasuredDistance(median, usable.minOf { it.confidence!! })
}

object DistanceRule : ContinuityRule {
    const val MIN_CONFIDENCE = 0.50
    const val MIN_TOLERANCE_M = 0.30
    const val RELATIVE_TOLERANCE = 0.20
    override val id = "distance"
    override fun applies(shot: ShotPlan) = shot.targetDistanceM != null

    override fun evaluate(ctx: RuleContext): RuleResult {
        val target = ctx.shot.targetDistanceM?.takeIf { it.isFinite() && it >= 0 }
            ?: return result(ctx, null, "The plan needs 1 valid distance in metres.")
        val tolerance = max(MIN_TOLERANCE_M, target * RELATIVE_TOLERANCE)
        val measurement = ctx.measuredDistance
        if (measurement != null && !measurement.reliable) {
            val confidence = measurement.confidence
            val reason = when {
                !measurement.metres.isFinite() || measurement.metres <= 0 ->
                    "Depth needs 1 valid distance above 0 m."
                confidence == null || confidence !in 0.0..1.0 ->
                    "Depth confidence is unavailable. At least ${(MIN_CONFIDENCE * 100).f(0)}% is required."
                else -> "Depth confidence was ${(confidence * 100).f(1)}%. At least ${(MIN_CONFIDENCE * 100).f(0)}% is required."
            }
            return result(ctx, null, reason)
        }
        val distance = measurement?.metres ?: run {
            val subject = ctx.subjectPosition() ?: return result(ctx, null, "Mark 1 subject or both ends of the axis.")
            ctx.tracked.map { it.position.distance(subject) }.median()
                ?: return result(ctx, null, "Distance needs at least 1 tracked camera position.")
        }
        val name = when {
            measurement != null -> "the surface at screen centre"
            ctx.setup.isSingleSubject -> ctx.setup.subjects.single().name
            ctx.shot.subject == SubjectFocus.BOTH -> "the midpoint"
            else -> ctx.shot.subjectName
        }
        return result(ctx, abs(distance - target) <= tolerance + EPS,
            "Camera was ${distance.f()} m from $name. The plan asks for ${target.f()} m within ${tolerance.f()} m.",
            "Allow 20% or 0.30 m, whichever is larger.")
    }
}
