package com.framelock.core.continuity

import com.framelock.core.model.*
import java.util.Locale
import kotlin.math.hypot

/** Poses are chronological tracking samples. Zero-only channels are treated as absent. */
data class RuleContext(
    val setup: SceneSetup,
    val shot: ShotPlan,
    val poses: List<CameraPose>,
    val previousShot: ShotPlan? = null,
    val previousLockedSpot: Vec2? = null,
    val lockedSpot: Vec2? = null,
    val hasPitch: Boolean = poses.any { it.trackingState == TrackingState.TRACKING && it.pitchRad != 0.0 },
    val hasHeight: Boolean = poses.any { it.trackingState == TrackingState.TRACKING && it.heightM != 0.0 }
) {
    internal fun pair(): ActorSetup? {
        val axis = setup.axes.firstOrNull() as? DialogueAxis ?: return null
        val a = setup.subjects.singleOrNull { it.id == axis.subjectA } ?: return null
        val b = setup.subjects.singleOrNull { it.id == axis.subjectB } ?: return null
        return ActorSetup(a.name, a.position, b.name, b.position)
    }

    internal fun subjectPosition(): Vec2? {
        val pair = pair()
        if (pair == null) {
            // A missing dialogue endpoint must never silently become the other subject.
            if (setup.axes.firstOrNull() is DialogueAxis || shot.subject == SubjectFocus.ACTOR_B) return null
            return setup.subjects.singleOrNull()?.position
        }
        return when (shot.subject) {
            SubjectFocus.ACTOR_A -> pair.actorA
            SubjectFocus.ACTOR_B -> pair.actorB
            SubjectFocus.BOTH -> Vec2((pair.actorA.x + pair.actorB.x) / 2, (pair.actorA.z + pair.actorB.z) / 2)
        }
    }

    internal val tracked get() = poses.filter { it.trackingState == TrackingState.TRACKING }
}

interface ContinuityRule {
    val id: String
    fun applies(shot: ShotPlan): Boolean
    fun evaluate(ctx: RuleContext): RuleResult
}

internal fun ContinuityRule.result(ctx: RuleContext, passed: Boolean?, reason: String, note: String = "") =
    RuleResult(id, ctx.shot.shotNumber, when (passed) {
        true -> RuleVerdict.PASS
        false -> RuleVerdict.FAIL
        null -> RuleVerdict.UNVERIFIED
    }, reason, note)

internal fun Double.f(digits: Int = 2) = String.format(Locale.US, "%.${digits}f", this)
internal fun Vec2.distance(other: Vec2) = hypot(x - other.x, z - other.z)
internal fun List<Double>.median(): Double? {
    if (isEmpty() || any { !it.isFinite() }) return null
    val sorted = sorted()
    return (sorted[(size - 1) / 2] + sorted[size / 2]) / 2
}

// Allow roundoff when comparing derived distances and angles at inclusive boundaries.
internal const val EPS = 1e-9
