package com.framelock.core.continuity

import com.framelock.core.model.*
import kotlin.math.abs

object AngleRule : ContinuityRule {
    const val TARGET_TOLERANCE_RAD = 0.17
    const val MIN_TILT_RAD = 0.17
    const val EYE_LEVEL_RAD = 0.14
    override val id = "pitch"
    override fun applies(shot: ShotPlan) = shot.angle != ShotAngle.DUTCH

    override fun evaluate(ctx: RuleContext): RuleResult {
        val pitches = ctx.tracked.map { it.pitchRad }
        val pitch = pitches.median()
        val target = ctx.shot.targetPitchRad
        if (!ctx.hasPitch || pitch == null || pitches.all { it == 0.0 } || target?.isFinite() == false)
            return result(ctx, null, "No usable pitch measurement in ${pitches.size} tracked samples.")
        val (ok, plan) = when {
            target != null -> (abs(pitch - target) <= TARGET_TOLERANCE_RAD + EPS) to
                "stay within $TARGET_TOLERANCE_RAD rad of ${target.f()} rad"
            ctx.shot.angle == ShotAngle.HIGH_ANGLE -> (pitch <= -MIN_TILT_RAD) to "aim down at least $MIN_TILT_RAD rad"
            ctx.shot.angle == ShotAngle.LOW_ANGLE -> (pitch >= MIN_TILT_RAD) to "aim up at least $MIN_TILT_RAD rad"
            ctx.shot.angle == ShotAngle.EYE_LEVEL -> (abs(pitch) <= EYE_LEVEL_RAD) to "stay within $EYE_LEVEL_RAD rad of level"
            else -> return result(ctx, null, "Pitch alone cannot measure roll from ${pitches.size} samples.")
        }
        return result(ctx, ok, "Median pitch was ${pitch.f()} rad. The plan asks you to $plan.", plan)
    }
}
