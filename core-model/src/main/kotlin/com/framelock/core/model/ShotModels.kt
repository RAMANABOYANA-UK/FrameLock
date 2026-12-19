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
    CLOUD_FALLBACK_DEMO,
    LOCAL
}

@Serializable
enum class Movement {
    STATIC, PAN, TILT, DOLLY_IN, DOLLY_OUT, TRACKING, ARC, PEDESTAL, HANDHELD, ZOOM
}

@Serializable
enum class ShotFormat {
    LANDSCAPE_16_9, PORTRAIT_9_16, SQUARE_1_1, PHOTO_4_3
}

/** An empty shotTypeId denotes a legacy shot without a library entry. Null targets are unspecified. */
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
    val notes: String = "",
    val shotTypeId: String = "",
    val movement: Movement = Movement.STATIC,
    val targetDistanceM: Double? = null,
    val targetPitchRad: Double? = null,
    val targetHeightM: Double? = null,
    val plannedPath: List<Vec2>? = null,
    val format: ShotFormat = ShotFormat.LANDSCAPE_16_9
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
