package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.LegalSide
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.SubjectFocus
import com.framelock.core.model.Vec2
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure-Kotlin 180-degree action axis geometry engine (no Android imports).
 *
 * Uses ARCore's right-handed XZ ground plane:
 * standing at Actor A looking toward Actor B (+forward) with +Y up,
 * +Z cross-product side is RIGHT and -Z cross-product side is LEFT.
 */
object ActionLine {

    const val DEFAULT_MIN_ACTOR_DISTANCE_METERS = 0.30
    const val ON_LINE_EPSILON_METERS = 0.02
    const val MIN_CAMERA_MARGIN_METERS = 0.25

    /** Legal side from where the camera stands. Null = too close to the line to tell. */
    fun legalSideFor(
        setup: ActorSetup,
        cameraPos: Vec2,
        marginMeters: Double = MIN_CAMERA_MARGIN_METERS,
        minActorDistanceMeters: Double = DEFAULT_MIN_ACTOR_DISTANCE_METERS
    ): LegalSide? {
        val d = signedDistanceFromAxis(setup, cameraPos, minActorDistanceMeters) ?: return null
        return when {
            d > marginMeters -> LegalSide.RIGHT
            d < -marginMeters -> LegalSide.LEFT
            else -> null
        }
    }

    /**
     * Distance between Actor A and Actor B on the ground plane in meters.
     */
    fun axisLengthMeters(setup: ActorSetup): Double =
        hypot(setup.actorB.x - setup.actorA.x, setup.actorB.z - setup.actorA.z)

    /**
     * Returns true when Actor A and Actor B are far enough apart to define a stable 180° line.
     */
    fun isValidAxis(
        setup: ActorSetup,
        minActorDistanceMeters: Double = DEFAULT_MIN_ACTOR_DISTANCE_METERS
    ): Boolean = axisLengthMeters(setup) >= minActorDistanceMeters

    /**
     * Signed perpendicular distance (meters) from the infinite A -> B line to [cameraPos].
     * Positive = [LegalSide.RIGHT] of A -> B; Negative = [LegalSide.LEFT] of A -> B.
     * Returns null if Actor A and Actor B are closer than [minActorDistanceMeters].
     */
    fun signedDistanceFromAxis(
        setup: ActorSetup,
        cameraPos: Vec2,
        minActorDistanceMeters: Double = DEFAULT_MIN_ACTOR_DISTANCE_METERS
    ): Double? {
        val dx = setup.actorB.x - setup.actorA.x
        val dz = setup.actorB.z - setup.actorA.z
        val length = hypot(dx, dz)
        if (length < minActorDistanceMeters) return null

        val ux = dx / length
        val uz = dz / length
        return ux * (cameraPos.z - setup.actorA.z) - uz * (cameraPos.x - setup.actorA.x)
    }

    /**
     * Classifies which side of the line [cameraPos] sits on.
     */
    fun classifySide(
        setup: ActorSetup,
        cameraPos: Vec2,
        onLineEpsilonMeters: Double = ON_LINE_EPSILON_METERS,
        minActorDistanceMeters: Double = DEFAULT_MIN_ACTOR_DISTANCE_METERS
    ): LegalSide? {
        val signedDist = signedDistanceFromAxis(setup, cameraPos, minActorDistanceMeters) ?: return null
        return when {
            abs(signedDist) <= onLineEpsilonMeters -> LegalSide.ON_LINE
            signedDist > 0.0 -> LegalSide.RIGHT
            else -> LegalSide.LEFT
        }
    }

    /**
     * Signed distance measured positive on [legalSide] and negative on the illegal side.
     * Returns null when the actor axis is too short or [legalSide] is [LegalSide.ON_LINE].
     */
    fun signedDistanceToLegalSide(
        setup: ActorSetup,
        cameraPos: Vec2,
        legalSide: LegalSide,
        minActorDistanceMeters: Double = DEFAULT_MIN_ACTOR_DISTANCE_METERS
    ): Double? {
        val raw = signedDistanceFromAxis(setup, cameraPos, minActorDistanceMeters) ?: return null
        return when (legalSide) {
            LegalSide.RIGHT -> raw
            LegalSide.LEFT -> -raw
            LegalSide.ON_LINE -> null
        }
    }

    /**
     * Derives expected screen direction for a shot on [legalSide] focusing on [subject].
     *
     * On the RIGHT side of A -> B, A sits screen-left and B sits screen-right:
     * - Actor A looks LEFT_TO_RIGHT toward B.
     * - Actor B looks RIGHT_TO_LEFT toward A.
     * On the LEFT side of A -> B, screen positions invert.
     */
    fun expectedScreenDirection(
        legalSide: LegalSide,
        subject: SubjectFocus
    ): ScreenDirection {
        if (subject == SubjectFocus.BOTH || legalSide == LegalSide.ON_LINE) {
            return ScreenDirection.CENTER
        }
        return when (legalSide) {
            LegalSide.RIGHT -> when (subject) {
                SubjectFocus.ACTOR_A -> ScreenDirection.LEFT_TO_RIGHT
                SubjectFocus.ACTOR_B -> ScreenDirection.RIGHT_TO_LEFT
                SubjectFocus.BOTH -> ScreenDirection.CENTER
            }
            LegalSide.LEFT -> when (subject) {
                SubjectFocus.ACTOR_A -> ScreenDirection.RIGHT_TO_LEFT
                SubjectFocus.ACTOR_B -> ScreenDirection.LEFT_TO_RIGHT
                SubjectFocus.BOTH -> ScreenDirection.CENTER
            }
            LegalSide.ON_LINE -> ScreenDirection.CENTER
        }
    }
}
