package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.*

fun distanceForShotSize(subjectHeightM: Double, frameFraction: Double, verticalFovRad: Double): Double {
    require(subjectHeightM.isFinite() && subjectHeightM > 0 && frameFraction > 0 && frameFraction <= 1)
    require(verticalFovRad > 0 && verticalFovRad < PI)
    return subjectHeightM / (frameFraction * 2 * tan(verticalFovRad / 2))
}

object DistanceRule : ContinuityRule {
    const val MIN_TOLERANCE_M = 0.30
    const val RELATIVE_TOLERANCE = 0.20
    override val id = "distance"
    override fun applies(shot: ShotPlan) = shot.targetDistanceM != null

    override fun evaluate(ctx: RuleContext): RuleResult {
        val target = ctx.shot.targetDistanceM?.takeIf { it.isFinite() && it >= 0 }
            ?: return result(ctx, null, "The plan needs 1 valid distance in metres.")
        val subject = ctx.subjectPosition() ?: return result(ctx, null, "Mark 1 subject or both ends of the axis.")
        val distance = ctx.tracked.map { it.position.distance(subject) }.median()
            ?: return result(ctx, null, "Distance needs at least 1 tracked camera position.")
        val tolerance = max(MIN_TOLERANCE_M, target * RELATIVE_TOLERANCE)
        val name = when {
            ctx.setup.isSingleSubject -> ctx.setup.subjects.single().name
            ctx.shot.subject == SubjectFocus.BOTH -> "the midpoint"
            else -> ctx.shot.subjectName
        }
        return result(ctx, abs(distance - target) <= tolerance + EPS,
            "Camera was ${distance.f()} m from $name. The plan asks for ${target.f()} m within ${tolerance.f()} m.",
            "Allow 20% or 0.30 m, whichever is larger.")
    }
}
