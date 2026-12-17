package com.framelock.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ShotSize {
    EXTREME_WIDE,
    WIDE,
    MEDIUM_WIDE,
    MEDIUM,
    MEDIUM_CLOSE_UP,
    CLOSE_UP,
    OVER_THE_SHOULDER
}

@Serializable
enum class ShotAngle {
    EYE_LEVEL,
    HIGH_ANGLE,
    LOW_ANGLE,
    DUTCH
}

@Serializable
enum class SubjectFocus {
    BOTH,
    ACTOR_A,
    ACTOR_B
}

@Serializable
enum class ScreenDirection {
    LEFT_TO_RIGHT,
    RIGHT_TO_LEFT,
    CENTER
}

@Serializable
enum class PlanSource {
    HARDCODED_DEMO,
    CLOUD_PARSED,
    CLOUD_FALLBACK_DEMO
}

/**
 * Planned shot specification used by live shoot guidance and post-take continuity checks.
 */
@Serializable
data class ShotPlan(
    val shotNumber: Int,
    val title: String,
    val shotSize: ShotSize,
    val angle: ShotAngle = ShotAngle.EYE_LEVEL,
    val subject: SubjectFocus,
    val subjectName: String,
    val expectedEyeline: ScreenDirection,
    val expectedScreenDirection: ScreenDirection,
    val legalSide: LegalSide,
    val intentionalLineCross: Boolean = false,
    val notes: String = ""
)

@Serializable
data class ScenePlan(
    val sceneId: String,
    val title: String,
    val actorAName: String,
    val actorBName: String,
    val shots: List<ShotPlan>,
    val source: PlanSource
)
