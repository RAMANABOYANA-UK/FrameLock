package com.framelock.core.continuity

import com.framelock.core.model.*

object LineRule : ContinuityRule {
    override val id = "line"
    override fun applies(shot: ShotPlan) = true

    override fun evaluate(ctx: RuleContext): RuleResult {
        val actors = ctx.pair() ?: return result(ctx, null, "The line needs 2 marked subjects.")
        if (!ActionLine.isValidAxis(actors) || !ActionLine.axisLengthMeters(actors).isFinite())
            return result(ctx, null, "Place the 2 actors at least 0.30 m apart.")
        if (ctx.tracked.isEmpty() || ctx.tracked.any { !it.x.isFinite() || !it.z.isFinite() })
            return result(ctx, null, "The line needs at least 1 valid tracked position.")
        if (ctx.shot.legalSide == LegalSide.ON_LINE)
            return result(ctx, null, "Choose 1 side before checking the line.")
        val (check, _) = TakeAnalyzer().evaluateLineCheck(
            actors, ctx.shot, ctx.poses, ctx.shot.intentionalLineCross
        )
        val verdict = if (check.inconclusive) null else check.passed
        return result(ctx, verdict, check.reason, "Ignore crossings up to 0.02 m or shorter than 150 ms.")
    }

    internal fun live(ctx: RuleContext): RuleResult {
        val input = SensorInput(ctx.poses.lastOrNull(), actors = ctx.pair(), legalSide = ctx.shot.legalSide)
        val distance = LiveRuleRegistry.measure(id, input) as? SensorReading.Metres
            ?: return result(ctx, null, "The live line needs 2 actors and 1 tracked camera position.")
        val side = if (distance.value < 0) "across the line" else "on the planned side"
        return result(ctx, distance.value >= 0, "Camera is ${kotlin.math.abs(distance.value).f()} m $side.",
            "Signed distance is measured from the 0 m line.")
    }
}
