package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.LegalSide
import com.framelock.core.model.LineEvaluation
import com.framelock.core.model.LineState
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.TrackingState
import kotlin.math.abs

data class ActionLineConfig(
    val minActorDistanceMeters: Double = ActionLine.DEFAULT_MIN_ACTOR_DISTANCE_METERS,
    val warningThresholdMeters: Double = 0.35,
    val hysteresisMeters: Double = 0.12
) {
    init {
        require(minActorDistanceMeters > 0.0)
        require(warningThresholdMeters > 0.0)
        require(hysteresisMeters >= 0.0)
    }
}

/**
 * Stateful per-shot continuity monitor with hysteresis and tracking-loss freeze.
 *
 * - Fires APPROACHING_LINE *before* the camera reaches the axis.
 * - Uses [ActionLineConfig.hysteresisMeters] deadband to prevent rapid flickering near thresholds.
 * - Freezes continuity state on tracking loss and never emits a false SAFE/green signal.
 * - Supports per-shot legal side and runtime "intentional cross" overrides.
 */
class ActionLineMonitor(
    private val setup: ActorSetup,
    private var activeShot: ShotPlan,
    private val config: ActionLineConfig = ActionLineConfig()
) {
    private var stableState: LineState = LineState.SAFE
    private var lastKnownSide: LegalSide = activeShot.legalSide
    private var intentionalCrossOverride: Boolean = activeShot.intentionalLineCross

    fun setActiveShot(shot: ShotPlan) {
        activeShot = shot
        intentionalCrossOverride = shot.intentionalLineCross
        stableState = LineState.SAFE
        lastKnownSide = shot.legalSide
    }

    fun setIntentionalCross(enabled: Boolean) {
        intentionalCrossOverride = enabled
    }

    fun isIntentionalCrossEnabled(): Boolean = intentionalCrossOverride

    fun evaluate(pose: CameraPose): LineEvaluation {
        val expectedDir = ActionLine.expectedScreenDirection(activeShot.legalSide, activeShot.subject)

        if (!ActionLine.isValidAxis(setup, config.minActorDistanceMeters)) {
            return LineEvaluation(
                state = LineState.AXIS_TOO_SHORT,
                currentSide = LegalSide.ON_LINE,
                legalSide = activeShot.legalSide,
                signedDistanceMeters = 0.0,
                absoluteDistanceMeters = 0.0,
                expectedScreenDirection = expectedDir,
                guidanceMessage = "Place Actor A and Actor B at least ${(config.minActorDistanceMeters * 100).toInt()} cm apart."
            )
        }

        // Tracking loss: freeze internal hysteresis state and never show a false green.
        if (pose.trackingState != TrackingState.TRACKING) {
            return LineEvaluation(
                state = LineState.TRACKING_LOST,
                currentSide = lastKnownSide,
                legalSide = activeShot.legalSide,
                signedDistanceMeters = 0.0,
                absoluteDistanceMeters = 0.0,
                expectedScreenDirection = expectedDir,
                guidanceMessage = "Move slowly to regain tracking."
            )
        }

        val dLegal = ActionLine.signedDistanceToLegalSide(
            setup = setup,
            cameraPos = pose.position,
            legalSide = activeShot.legalSide,
            minActorDistanceMeters = config.minActorDistanceMeters
        ) ?: return LineEvaluation(
            state = LineState.AXIS_TOO_SHORT,
            currentSide = LegalSide.ON_LINE,
            legalSide = activeShot.legalSide,
            signedDistanceMeters = 0.0,
            absoluteDistanceMeters = 0.0,
            expectedScreenDirection = expectedDir,
            guidanceMessage = "Invalid legal side configuration."
        )

        val currentSide = ActionLine.classifySide(
            setup = setup,
            cameraPos = pose.position,
            minActorDistanceMeters = config.minActorDistanceMeters
        ) ?: lastKnownSide
        lastKnownSide = currentSide

        val nextState = computeNextStateWithHysteresis(dLegal)
        stableState = nextState

        val effectiveState = if (nextState == LineState.CROSSED_LINE && intentionalCrossOverride) {
            LineState.INTENTIONAL_CROSS
        } else {
            nextState
        }

        val moveHint = if (effectiveState == LineState.CROSSED_LINE || effectiveState == LineState.APPROACHING_LINE) {
            activeShot.legalSide
        } else {
            null
        }

        val message = buildGuidanceMessage(effectiveState, activeShot.legalSide)

        return LineEvaluation(
            state = effectiveState,
            currentSide = currentSide,
            legalSide = activeShot.legalSide,
            signedDistanceMeters = dLegal,
            absoluteDistanceMeters = abs(dLegal),
            expectedScreenDirection = expectedDir,
            guidanceMessage = message,
            moveHintDirection = moveHint
        )
    }

    private fun computeNextStateWithHysteresis(dLegal: Double): LineState {
        val warn = config.warningThresholdMeters
        val hyst = config.hysteresisMeters

        return when (stableState) {
            LineState.SAFE -> when {
                dLegal < 0.0 -> LineState.CROSSED_LINE
                dLegal <= warn -> LineState.APPROACHING_LINE
                else -> LineState.SAFE
            }

            LineState.APPROACHING_LINE -> when {
                dLegal < 0.0 -> LineState.CROSSED_LINE
                dLegal >= warn + hyst -> LineState.SAFE
                else -> LineState.APPROACHING_LINE
            }

            LineState.CROSSED_LINE,
            LineState.INTENTIONAL_CROSS -> when {
                dLegal >= warn + hyst -> LineState.SAFE
                dLegal >= hyst -> LineState.APPROACHING_LINE
                else -> LineState.CROSSED_LINE
            }

            LineState.TRACKING_LOST,
            LineState.AXIS_TOO_SHORT -> when {
                dLegal < 0.0 -> LineState.CROSSED_LINE
                dLegal <= warn -> LineState.APPROACHING_LINE
                else -> LineState.SAFE
            }
        }
    }

    private fun buildGuidanceMessage(state: LineState, legalSide: LegalSide): String {
        val backDirection = when (legalSide) {
            LegalSide.LEFT -> "left"
            LegalSide.RIGHT -> "right"
            LegalSide.ON_LINE -> "back"
        }
        return when (state) {
            LineState.SAFE -> "On the legal side. Framing locked."
            LineState.APPROACHING_LINE -> "Approaching the 180° line. Stay to the $backDirection."
            LineState.CROSSED_LINE -> "You crossed the line. Move back to the $backDirection."
            LineState.INTENTIONAL_CROSS -> "Intentional cross logged for this shot."
            LineState.TRACKING_LOST -> "Move slowly to regain tracking."
            LineState.AXIS_TOO_SHORT -> "Move actors farther apart to set the action line."
        }
    }
}
