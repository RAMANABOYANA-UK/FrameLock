package com.framelock.core.model

import kotlinx.serialization.Serializable

/**
 * Explicit published weights for the post-take continuity score.
 * Weights always sum to 100 so every score is explainable to creators and judges.
 */
@Serializable
data class ScoreWeights(
    val lineWeight: Int = 50,
    val eyelineWeight: Int = 30,
    val framingWeight: Int = 20
) {
    init {
        require(lineWeight >= 0 && eyelineWeight >= 0 && framingWeight >= 0) {
            "Score weights must be non-negative"
        }
        require(lineWeight + eyelineWeight + framingWeight == 100) {
            "Score weights must sum to 100, got ${lineWeight + eyelineWeight + framingWeight}"
        }
    }
}

@Serializable
data class CheckOutcome(
    val checkName: String,
    val passed: Boolean,
    val weight: Int,
    val earnedPoints: Int,
    val reason: String,
    val inconclusive: Boolean = false   // could not be verified; left out of the score
)

@Serializable
data class LineCrossingEvent(
    val startMs: Long,
    val endMs: Long,
    val maxCrossDepthMeters: Double
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/**
 * Per-sampled-frame output from on-device MediaPipe Face Landmarker (Member 2 Android analyzer).
 */
@Serializable
data class FrameVisionObservation(
    val timestampMs: Long,
    val faceDetected: Boolean,
    val headYawDegrees: Double? = null,
    val faceHeightRatio: Double? = null,
    val faceCenterX: Double? = null,
    val faceCenterY: Double? = null
)

@Serializable
data class TakeReview(
    val shotNumber: Int,
    val shotTitle: String,
    val intentionalCross: Boolean,
    val lineCheck: CheckOutcome,
    val eyelineCheck: CheckOutcome,
    val framingCheck: CheckOutcome,
    val totalScore: Int,
    val weights: ScoreWeights,
    val recommendRetake: Boolean,
    val summaryHeadline: String,
    val crossingEvents: List<LineCrossingEvent> = emptyList(),
    val extraChecks: List<CheckOutcome> = emptyList()
) {
    /** A measured zero is a score. The legacy totalScore alone cannot distinguish it. */
    val scoreOrNull: Int?
        get() = totalScore.takeIf {
            listOf(lineCheck, eyelineCheck, framingCheck).any { !it.inconclusive && it.weight > 0 }
        }

    companion object {
        const val UNSCORED = "Not scored — none of the 3 published checks could be verified."
    }
}

@Serializable
enum class RuleVerdict { PASS, FAIL, UNVERIFIED }

@Serializable
data class RuleResult(
    val ruleId: String,
    val shotNumber: Int,
    val verdict: RuleVerdict,
    val reason: String,
    val thresholdNote: String = ""
) {
    fun toCheckOutcome() = CheckOutcome(
        checkName = ruleId, passed = verdict == RuleVerdict.PASS,
        weight = 0, earnedPoints = 0, reason = reason,
        inconclusive = verdict == RuleVerdict.UNVERIFIED
    )
}
