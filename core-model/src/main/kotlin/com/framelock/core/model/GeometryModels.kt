package com.framelock.core.model

import kotlinx.serialization.Serializable

@Serializable
data class MotionSample(val timestampMs: Long, val gyroMagnitudeRadS: Double)

/**
 * 2D point on the AR ground plane using ARCore's (x, z) horizontal coordinates in meters.
 */
@Serializable
data class Vec2(
    val x: Double,
    val z: Double
)

/**
 * Tracking health reported by the ARCore session (Member 1 -> Member 2).
 */
@Serializable
enum class TrackingState {
    TRACKING,
    PAUSED,
    LOST
}

/**
 * Ground-plane camera pose emitted by Member 1's ARCore Shared Camera tracker.
 */
@Serializable
data class CameraPose(
    val timestampMs: Long,
    val x: Double,
    val z: Double,
    val yawRad: Double,
    val trackingState: TrackingState = TrackingState.TRACKING,
    val pitchRad: Double = 0.0, // Positive looks up.
    val heightM: Double = 0.0 // World Y relative to the session origin.
) {
    val position: Vec2 get() = Vec2(x, z)
}

/**
 * Anchor positions for the two dialogue subjects on the floor plane.
 */
@Serializable
data class ActorSetup(
    val actorAName: String = "Actor A",
    val actorA: Vec2,
    val actorBName: String = "Actor B",
    val actorB: Vec2
) {
    fun toSceneSetup(): SceneSetup = SceneSetup(
        subjects = listOf(Subject("A", actorAName, actorA), Subject("B", actorBName, actorB)),
        axes = listOf(DialogueAxis("A", "B"))
    )
}

/**
 * Side of the 180-degree action axis looking from Actor A toward Actor B.
 */
@Serializable
enum class LegalSide {
    LEFT,
    RIGHT,
    ON_LINE
}

/**
 * Real-time continuity guidance state consumed by Member 3's Shoot View UI.
 */
@Serializable
enum class LineState {
    SAFE,
    APPROACHING_LINE,
    CROSSED_LINE,
    INTENTIONAL_CROSS,
    TRACKING_LOST,
    AXIS_TOO_SHORT
}

/**
 * Instantaneous evaluation of the camera relative to the 180-degree action line.
 */
@Serializable
data class LineEvaluation(
    val state: LineState,
    val currentSide: LegalSide,
    val legalSide: LegalSide,
    val signedDistanceMeters: Double,
    val absoluteDistanceMeters: Double,
    val expectedScreenDirection: ScreenDirection,
    val guidanceMessage: String,
    val moveHintDirection: LegalSide? = null
)
