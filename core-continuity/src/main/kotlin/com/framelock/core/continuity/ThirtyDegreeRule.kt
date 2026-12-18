package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.*

object ThirtyDegreeRule : ContinuityRule {
    const val MIN_DEGREES = 30.0
    override val id = "thirty_degree"
    override fun applies(shot: ShotPlan) = true

    fun matches(ctx: RuleContext) = ctx.previousShot?.let {
        it.shotSize == ctx.shot.shotSize && it.subject == ctx.shot.subject
    } == true

    override fun evaluate(ctx: RuleContext): RuleResult {
        val previous = ctx.previousLockedSpot
        val subject = ctx.subjectPosition()
        val poses = ctx.tracked
        val x = poses.map { it.x }.median()
        val z = poses.map { it.z }.median()
        if (!matches(ctx) || previous == null || subject == null || x == null || z == null)
            return result(ctx, null, "The 30 degree check needs a matching previous lock, subject and tracked camera.")
        val current = Vec2(x, z)
        if (subject.distance(previous) <= EPS || subject.distance(current) <= EPS)
            return result(ctx, null, "The camera and subject coincide at 1 or both positions.")
        fun bearing(p: Vec2) = atan2(p.x - subject.x, subject.z - p.z)
        val delta = bearing(current) - bearing(previous)
        if (!delta.isFinite()) return result(ctx, null, "The 30 degree check needs 2 valid bearings.")
        val degrees = Math.toDegrees(abs(atan2(sin(delta), cos(delta))))
        val ok = degrees + EPS >= MIN_DEGREES
        val reason = "Camera moved ${degrees.f(1)} degrees from shot ${ctx.previousShot?.shotNumber}."
        val note = "Move at least 30 degrees around the subject or change shot size."
        return result(ctx, ok, if (ok) reason else "$reason $note", note)
    }
}
