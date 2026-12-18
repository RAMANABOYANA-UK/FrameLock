package com.framelock.app

import com.framelock.core.continuity.RuleContext
import com.framelock.core.continuity.MeasuredDistance
import com.framelock.core.continuity.RuleRegistry
import com.framelock.core.model.*

/** Evaluate each pose. Rendering is throttled separately, using elapsed time rather than CSV time. */
internal class LiveShotPanel {
    private val poses = ArrayDeque<CameraPose>()

    fun clear() = poses.clear()

    fun evaluate(shot: ShotPlan, setup: ActorSetup?, lock: Vec2?, pose: CameraPose): List<RuleResult> =
        evaluateScene(shot, setup?.toSceneSetup(), lock, pose, emptyList())

    fun evaluateScene(shot: ShotPlan, setup: SceneSetup?, lock: Vec2?, pose: CameraPose,
                      motion: List<MotionSample>, depth: MeasuredDistance? = null): List<RuleResult> {
        if (pose.trackingState != TrackingState.TRACKING || pose.timestampMs < (poses.lastOrNull()?.timestampMs ?: 0L))
            clear()
        if (pose.trackingState == TrackingState.TRACKING) poses.addLast(pose)
        while (poses.isNotEmpty() && poses.first().timestampMs < pose.timestampMs - RuleRegistry.LIVE_WINDOW_MS)
            poses.removeFirst()

        val context = RuleContext(setup ?: SceneSetup(emptyList()), shot, poses.toList(),
            lockedSpot = lock, motionSamples = motion, measuredDistance = depth)
        return RuleRegistry.evaluateLive(context, includeShake = true).map { result ->
            when {
                result.ruleId == "shake" && motion.isEmpty() ->
                    result.copy(verdict = RuleVerdict.UNVERIFIED, reason = "Not verified. 0 gyro samples available.")
                pose.trackingState != TrackingState.TRACKING ->
                    result.copy(verdict = RuleVerdict.UNVERIFIED, reason = "0 tracked poses available right now.")
                result.ruleId == "line" && lock == null ->
                    result.copy(verdict = RuleVerdict.UNVERIFIED, reason = "Place 2 actors and lock the master side.")
                else -> result
            }
        }
    }
}
