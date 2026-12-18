package com.framelock.core.continuity

import com.framelock.core.model.Movement
import com.framelock.core.model.RuleResult
import com.framelock.core.model.ShotPlan

object ShakeRule : ContinuityRule {
    override val id = "shake"
    const val MIN_SAMPLES = 15
    const val MIN_DURATION_MS = 1000L
    const val STATIC_LIMIT = 0.35
    const val HANDHELD_LIMIT = 0.80
    const val MOVING_LIMIT = 0.50

    private val moving = setOf(Movement.PAN, Movement.DOLLY_IN, Movement.DOLLY_OUT, Movement.ARC)
    override fun applies(shot: ShotPlan) =
        shot.movement == Movement.STATIC || shot.movement == Movement.HANDHELD || shot.movement in moving

    override fun evaluate(ctx: RuleContext): RuleResult {
        val samples = ctx.motionSamples
        val duration = if (samples.isEmpty()) 0L else samples.last().timestampMs - samples.first().timestampMs
        if (samples.size < MIN_SAMPLES || duration < MIN_DURATION_MS)
            return result(ctx, null, "Not verified. Got ${samples.size} gyro samples over $duration ms. Need at least 15 samples over 1000 ms.")
        val movement = ctx.shot.movement
        val limit = when (movement) {
            Movement.STATIC -> STATIC_LIMIT
            Movement.HANDHELD -> HANDHELD_LIMIT
            in moving -> MOVING_LIMIT
            else -> return result(ctx, null, "No shake limit for shot ${ctx.shot.shotNumber}.")
        }
        val rms = LiveRuleRegistry.gyroRms(samples, movement in moving) as? SensorReading.RadiansPerSecond
            ?: return result(ctx, null, "Not verified. Need 15 valid gyro samples in time order.")
        val note = "Keep shake at or below ${limit.f()} rad/s."
        return result(ctx, rms.value <= limit + EPS, "Shake was ${rms.value.f()} rad/s. $note", note)
    }
}
