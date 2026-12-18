package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.MotionSample
import com.framelock.core.model.CameraPose
import com.framelock.core.model.CheckOutcome
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.LineCrossingEvent
import com.framelock.core.model.ScoreWeights
import com.framelock.core.model.SceneSetup
import com.framelock.core.model.ScreenDirection
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.ShotSize
import com.framelock.core.model.SubjectFocus
import com.framelock.core.model.TakeReview
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import java.util.Locale
import kotlin.math.roundToInt

data class TakeAnalysisConfig(
    val weights: ScoreWeights = ScoreWeights(50, 30, 20),
    val minActorDistanceMeters: Double = ActionLine.DEFAULT_MIN_ACTOR_DISTANCE_METERS,
    val eyelineYawThresholdDegrees: Double = 6.0,
    val retakeScoreThreshold: Int = 70,
    val crossingToleranceMeters: Double = 0.02,   // ARCore jitter: touching the line is not crossing it
    val minCrossingDurationMs: Long = 150,        // ignore single-frame glitches
    val minTrackedFraction: Double = 0.8,         // below this the line check is inconclusive
    val minEyelineSamples: Int = 3
)

/**
 * Deterministic + on-device vision post-take continuity evaluator.
 *
 * 1. Line Check (deterministic, from ARCore pose log)
 * 2. Eyeline Check (from on-device MediaPipe Face Landmarker median head-yaw)
 * 3. Framing Check (explainable subject size & composition check vs planned shotSize)
 *
 * Prop checking is intentionally excluded from MVP and reserved for future work.
 */
class TakeAnalyzer(
    private val config: TakeAnalysisConfig = TakeAnalysisConfig()
) {
    fun analyzeTake(
        setup: ActorSetup,
        shot: ShotPlan,
        poseLog: List<CameraPose>,
        visionObservations: List<FrameVisionObservation>,
        intentionalCrossOverride: Boolean = shot.intentionalLineCross,
        previousShot: ShotPlan? = null,
        previousLockedSpot: Vec2? = null,
        lockedSpot: Vec2? = null,
        motionSamples: List<MotionSample> = emptyList(),
        measuredDistance: MeasuredDistance? = null
    ): TakeReview = analyzeTake(setup.toSceneSetup(), shot, poseLog, visionObservations,
        intentionalCrossOverride, previousShot, previousLockedSpot, lockedSpot, motionSamples, measuredDistance)

    fun analyzeTake(
        setup: SceneSetup,
        shot: ShotPlan,
        poseLog: List<CameraPose>,
        visionObservations: List<FrameVisionObservation>,
        intentionalCrossOverride: Boolean = shot.intentionalLineCross,
        previousShot: ShotPlan? = null,
        previousLockedSpot: Vec2? = null,
        lockedSpot: Vec2? = null,
        motionSamples: List<MotionSample> = emptyList(),
        measuredDistance: MeasuredDistance? = null
    ): TakeReview {
        val single = setup.isSingleSubject
        val pair = setup.dialoguePair()
        val (lineOutcome, crossingEvents) = if (single) {
            CheckOutcome("180° Line Check", false, 0, 0,
                "Not applicable for 1 subject without an action axis.", inconclusive = true) to emptyList()
        } else if (pair == null) {
            CheckOutcome("180° Line Check", false, config.weights.lineWeight, 0,
                "The line needs 2 marked speakers.", inconclusive = true) to emptyList()
        } else evaluateLineCheck(
            setup = pair,
            shot = shot,
            poseLog = poseLog,
            intentionalCross = intentionalCrossOverride
        )
        val eyelineOutcome = if (single && visionObservations.none { it.faceDetected && it.headYawDegrees != null })
            CheckOutcome("Eyeline Check", false, config.weights.eyelineWeight, 0,
                "0 usable face angles for this subject.", inconclusive = true)
        else evaluateEyelineCheck(shot, visionObservations)
        val framingOutcome = if (single && visionObservations.none { it.faceDetected && it.faceHeightRatio != null && it.faceCenterX != null && it.faceCenterY != null })
            CheckOutcome("Framing Check", false, config.weights.framingWeight, 0,
                "0 usable face positions for this subject.", inconclusive = true)
        else evaluateFramingCheck(shot, visionObservations)

        val checks = listOf(lineOutcome, eyelineOutcome, framingOutcome)
        val verified = checks.filter { !it.inconclusive }
        val possible = verified.sumOf { it.weight }
        val totalScore = if (possible == 0) {
            0
        } else {
            (verified.sumOf { it.earnedPoints } * 100.0 / possible).roundToInt()
        }

        val lineBad = !lineOutcome.passed && !lineOutcome.inconclusive
        val eyelineBad = !eyelineOutcome.passed && !eyelineOutcome.inconclusive
        val recommendRetake = possible > 0 && (
            lineBad || (!single && lineOutcome.inconclusive) || eyelineBad || totalScore < config.retakeScoreThreshold
        )

        val headline = if (possible == 0) TakeReview.UNSCORED else buildHeadline(
            totalScore = totalScore,
            lineOutcome = lineOutcome,
            eyelineOutcome = eyelineOutcome,
            framingOutcome = framingOutcome,
            recommendRetake = recommendRetake
        )

        return TakeReview(
            shotNumber = shot.shotNumber,
            shotTitle = shot.title,
            intentionalCross = !single && intentionalCrossOverride,
            lineCheck = lineOutcome,
            eyelineCheck = eyelineOutcome,
            framingCheck = framingOutcome,
            totalScore = totalScore,
            weights = config.weights,
            recommendRetake = recommendRetake,
            summaryHeadline = headline,
            crossingEvents = crossingEvents,
            extraChecks = RuleRegistry.advisory(RuleContext(
                setup, shot, poseLog.filter { it.trackingState == TrackingState.TRACKING },
                previousShot, previousLockedSpot, lockedSpot, motionSamples = motionSamples,
                measuredDistance = measuredDistance
            ))
        )
    }

    internal fun evaluateLineCheck(
        setup: ActorSetup,
        shot: ShotPlan,
        poseLog: List<CameraPose>,
        intentionalCross: Boolean
    ): Pair<CheckOutcome, List<LineCrossingEvent>> {
        val weight = config.weights.lineWeight
        val name = "180° Line Check"

        if (!ActionLine.isValidAxis(setup, config.minActorDistanceMeters)) {
            return CheckOutcome(
                name,
                false,
                weight,
                0,
                "Actor markers were too close together to define a valid 180° line.",
                inconclusive = true
            ) to emptyList()
        }

        val tracked = poseLog.filter { it.trackingState == TrackingState.TRACKING }
        val trackedFraction = if (poseLog.isEmpty()) 0.0 else tracked.size.toDouble() / poseLog.size
        if (tracked.isEmpty() || trackedFraction < config.minTrackedFraction) {
            val why = if (poseLog.isEmpty()) {
                "No camera poses were recorded."
            } else {
                "AR tracking was lost for ${((1 - trackedFraction) * 100).toInt()}% of this take."
            }
            return CheckOutcome(
                name,
                false,
                weight,
                0,
                "$why The line could not be verified; retake, or confirm by eye.",
                inconclusive = true
            ) to emptyList()
        }

        val takeStartMs = tracked.first().timestampMs
        val events = mutableListOf<LineCrossingEvent>()
        val run = ArrayList<Pair<Long, Double>>() // consecutive illegal samples: (timestamp, depth)
        fun closeRun() {
            if (run.size >= 2 && run.last().first - run.first().first >= config.minCrossingDurationMs) {
                events += LineCrossingEvent(run.first().first, run.last().first, run.maxOf { it.second })
            }
            run.clear()
        }
        for (pose in tracked) {
            val d = ActionLine.signedDistanceToLegalSide(
                setup, pose.position, shot.legalSide, config.minActorDistanceMeters
            ) ?: continue
            if (d < -config.crossingToleranceMeters) run += pose.timestampMs to -d else closeRun()
        }
        closeRun()

        if (events.isEmpty()) {
            return CheckOutcome(
                name,
                true,
                weight,
                weight,
                "Camera stayed on the legal ${shot.legalSide.name.lowercase(Locale.US)} side for the full take."
            ) to emptyList()
        }
        if (intentionalCross) {
            return CheckOutcome(
                name,
                true,
                weight,
                weight,
                "Line cross marked as intentional (${events.size} crossing segment logged)."
            ) to events
        }
        val first = events.first()
        val reason = String.format(
            Locale.US,
            "Crossed the 180° line at %.1fs (%.1fs across, max %.2fm onto illegal side).",
            (first.startMs - takeStartMs).coerceAtLeast(0L) / 1000.0,
            first.durationMs / 1000.0,
            first.maxCrossDepthMeters
        )
        return CheckOutcome(name, false, weight, 0, reason) to events
    }

    internal fun evaluateEyelineCheck(
        shot: ShotPlan,
        observations: List<FrameVisionObservation>
    ): CheckOutcome {
        val weight = config.weights.eyelineWeight
        val yawSamples = observations.mapNotNull { obs ->
            if (obs.faceDetected) obs.headYawDegrees else null
        }

        if (shot.subject == SubjectFocus.BOTH && shot.expectedEyeline == ScreenDirection.CENTER) {
            return CheckOutcome(
                checkName = "Eyeline Check",
                passed = true,
                weight = weight,
                earnedPoints = weight,
                reason = "Two-shot master establishes baseline eyelines between both actors."
            )
        }

        if (yawSamples.size < config.minEyelineSamples) {
            return CheckOutcome(
                "Eyeline Check",
                false,
                weight,
                0,
                "Face was clear in only ${yawSamples.size} sampled frames, so ${shot.subjectName}'s eyeline could not be verified.",
                inconclusive = true
            )
        }

        val sorted = yawSamples.sorted()
        val mid = sorted.size / 2
        val medianYaw = if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
        val observedDirection = when {
            medianYaw > config.eyelineYawThresholdDegrees -> ScreenDirection.LEFT_TO_RIGHT
            medianYaw < -config.eyelineYawThresholdDegrees -> ScreenDirection.RIGHT_TO_LEFT
            else -> ScreenDirection.CENTER
        }

        val passed = observedDirection == shot.expectedEyeline
        val reason = if (passed) {
            "${shot.subjectName} looks ${formatDirection(observedDirection)} as planned (median yaw ${formatYaw(medianYaw)})."
        } else {
            "Eyeline mismatch: ${shot.subjectName} looked ${formatDirection(observedDirection)} instead of ${formatDirection(shot.expectedEyeline)} (median yaw ${formatYaw(medianYaw)})."
        }

        return CheckOutcome(
            checkName = "Eyeline Check",
            passed = passed,
            weight = weight,
            earnedPoints = if (passed) weight else 0,
            reason = reason
        )
    }

    internal fun evaluateFramingCheck(
        shot: ShotPlan,
        observations: List<FrameVisionObservation>
    ): CheckOutcome {
        val weight = config.weights.framingWeight
        val validFrames = observations.filter {
            it.faceDetected && it.faceHeightRatio != null && it.faceCenterX != null && it.faceCenterY != null
        }

        if (validFrames.isEmpty()) {
            if (shot.shotSize == ShotSize.WIDE || shot.shotSize == ShotSize.EXTREME_WIDE) {
                return CheckOutcome(
                    checkName = "Framing Check",
                    passed = true,
                    weight = weight,
                    earnedPoints = weight,
                    reason = "Wide shot accepted (subjects occupy wider environment)."
                )
            }
            return CheckOutcome(
                checkName = "Framing Check",
                passed = false,
                weight = weight,
                earnedPoints = 0,
                reason = "Subject face was not clearly visible in sampled frames for ${formatShotSize(shot.shotSize)}, so framing could not be verified.",
                inconclusive = true
            )
        }

        val avgRatio = validFrames.mapNotNull { it.faceHeightRatio }.average()
        val avgX = validFrames.mapNotNull { it.faceCenterX }.average()
        val avgY = validFrames.mapNotNull { it.faceCenterY }.average()

        val (minRatio, maxRatio) = expectedFaceHeightRange(shot.shotSize)
        val sizeOk = avgRatio in minRatio..maxRatio
        val positionOk = avgX in 0.15..0.85 && avgY in 0.12..0.82
        val passed = sizeOk && positionOk

        val reason = when {
            !sizeOk && avgRatio < minRatio -> String.format(
                Locale.US,
                "Subject too small for %s (face %.0f%% of frame, expected %.0f%%–%.0f%%).",
                formatShotSize(shot.shotSize),
                avgRatio * 100.0,
                minRatio * 100.0,
                maxRatio * 100.0
            )
            !sizeOk && avgRatio > maxRatio -> String.format(
                Locale.US,
                "Subject too tight for %s (face %.0f%% of frame, expected %.0f%%–%.0f%%).",
                formatShotSize(shot.shotSize),
                avgRatio * 100.0,
                minRatio * 100.0,
                maxRatio * 100.0
            )
            !positionOk -> String.format(
                Locale.US,
                "Subject near frame edge (x=%.2f, y=%.2f); re-center inside rule-of-thirds.",
                avgX,
                avgY
            )
            else -> String.format(
                Locale.US,
                "Framing fits %s (face %.0f%% of frame, well-centered).",
                formatShotSize(shot.shotSize),
                avgRatio * 100.0
            )
        }

        return CheckOutcome(
            checkName = "Framing Check",
            passed = passed,
            weight = weight,
            earnedPoints = if (passed) weight else 0,
            reason = reason
        )
    }

    private fun expectedFaceHeightRange(shotSize: ShotSize): Pair<Double, Double> = when (shotSize) {
        ShotSize.EXTREME_WIDE -> 0.02 to 0.12
        ShotSize.WIDE -> 0.03 to 0.18
        ShotSize.MEDIUM_WIDE -> 0.07 to 0.24
        ShotSize.MEDIUM -> 0.11 to 0.32
        ShotSize.OVER_THE_SHOULDER -> 0.14 to 0.42
        ShotSize.MEDIUM_CLOSE_UP -> 0.18 to 0.45
        ShotSize.CLOSE_UP -> 0.28 to 0.72
    }

    private fun formatDirection(direction: ScreenDirection): String = when (direction) {
        ScreenDirection.LEFT_TO_RIGHT -> "left-to-right"
        ScreenDirection.RIGHT_TO_LEFT -> "right-to-left"
        ScreenDirection.CENTER -> "center"
    }

    private fun formatShotSize(size: ShotSize): String = size.name.lowercase(Locale.US).replace('_', ' ')

    private fun formatYaw(yawDeg: Double): String = String.format(Locale.US, "%+.1f°", yawDeg)

    private fun buildHeadline(
        totalScore: Int,
        lineOutcome: CheckOutcome,
        eyelineOutcome: CheckOutcome,
        framingOutcome: CheckOutcome,
        recommendRetake: Boolean
    ): String {
        val issues = buildList {
            if (lineOutcome.weight > 0) {
                if (lineOutcome.inconclusive) add("180° line not verified")
                else if (!lineOutcome.passed) add("180° line crossed")
            }

            if (eyelineOutcome.inconclusive) add("eyeline not verified")
            else if (!eyelineOutcome.passed) add("eyeline mismatch")

            if (framingOutcome.inconclusive) add("framing not verified")
            else if (!framingOutcome.passed) add("framing off target")
        }
        return when {
            !recommendRetake && issues.isEmpty() -> "Continuity $totalScore/100 · Good take"
            !recommendRetake -> {
                val detail = issues.joinToString(", ").replaceFirstChar { it.uppercase() }
                "Continuity $totalScore/100 · $detail"
            }
            issues.isEmpty() -> "Continuity $totalScore/100 · Retake?"
            else -> {
                val detail = issues.joinToString(", ").replaceFirstChar { it.uppercase() }
                "Continuity $totalScore/100 · $detail. Retake?"
            }
        }
    }
}
