package com.framelock.core.continuity

import com.framelock.core.model.RuleResult

object RuleRegistry {
    const val LIVE_WINDOW_MS = 2000L
    val rules: List<ContinuityRule> = listOf(LineRule, AngleRule, DistanceRule, ThirtyDegreeRule, PathRule)
    private val byId = rules.associateBy { it.id } + PathRule.measurementIds.values.associateWith { PathRule }
    operator fun get(id: String): ContinuityRule? = byId[id]

    private fun applicable(ctx: RuleContext) = rules.filter {
        it.applies(ctx.shot) && !(ctx.setup.isSingleSubject && (it == LineRule || it == ThirtyDegreeRule)) &&
            (it != ThirtyDegreeRule || ThirtyDegreeRule.matches(ctx))
    }

    fun evaluateAll(ctx: RuleContext): List<RuleResult> = applicable(ctx).map { it.evaluate(ctx) }

    internal fun advisory(ctx: RuleContext) = applicable(ctx).filterNot { it == LineRule }
        .map { it.evaluate(ctx).toCheckOutcome() }

    fun evaluateLive(ctx: RuleContext): List<RuleResult> {
        val end = ctx.poses.lastOrNull()?.timestampMs ?: 0L
        val window = ctx.copy(poses = ctx.poses.filter { it.timestampMs in (end - LIVE_WINDOW_MS)..end })
        return buildList {
            if (!ctx.setup.isSingleSubject) add(LineRule.live(window))
            if (AngleRule.applies(ctx.shot)) add(AngleRule.evaluate(window))
            if (DistanceRule.applies(ctx.shot)) add(DistanceRule.evaluate(window))
        }
    }
}
