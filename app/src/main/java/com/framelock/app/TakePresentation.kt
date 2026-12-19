package com.framelock.app

import com.framelock.core.model.*
import java.util.Locale

internal enum class TakeSource { LIVE, REPLAY, STAGED, NONE }

internal fun takeSource(live: Boolean, replay: Boolean, testActors: Boolean) = when {
    replay -> TakeSource.REPLAY
    testActors -> TakeSource.STAGED
    live -> TakeSource.LIVE
    else -> TakeSource.NONE
}

internal fun needsGyro(source: TakeSource, recording: Boolean, liveShot: Boolean) =
    source == TakeSource.LIVE && (recording || liveShot)

internal data class TakeButtons(
    val start: Boolean, val stop: Boolean, val previous: Boolean, val next: Boolean
) {
    val reset get() = !stop
}

internal fun takeButtons(index: Int, count: Int, locked: Boolean, tracking: TrackingState?, recording: Boolean,
                         replay: Boolean = false) =
    TakeButtons(
        start = !recording && locked && (tracking == TrackingState.TRACKING || replay),
        stop = recording,
        previous = !recording && index > 0,
        next = !recording && index + 1 < count
    )

internal fun takeHint(locked: Boolean, tracking: TrackingState?, recording: Boolean, replay: Boolean) = when {
    !locked -> "Lock the shot first"
    !replay && tracking != TrackingState.TRACKING -> if (recording) "Tracking lost · Stop is available" else "Tracking lost"
    else -> ""
}

internal fun verdictColor(verdict: RuleVerdict) = when (verdict) {
    RuleVerdict.PASS -> LineWarning.GREEN.color
    RuleVerdict.FAIL -> LineWarning.RED.color
    RuleVerdict.UNVERIFIED -> LineWarning.GREY.color
}

internal fun ruleName(id: String) = when (id) {
    "pitch" -> "Pitch"
    "distance" -> "Distance"
    "line" -> "Action line"
    "path" -> "Camera path"
    "shake" -> "Shake"
    "thirty_degree" -> "30° cut"
    else -> id
}

internal data class ReviewRow(val title: String, val verdict: RuleVerdict, val reason: String, val points: String = "",
    val applicable: Boolean = true) {
    val label get() = when (verdict) {
        RuleVerdict.PASS -> "Pass"
        RuleVerdict.FAIL -> "Fail"
        RuleVerdict.UNVERIFIED -> if (!applicable) "Not applicable" else "Not verified"
    }
}

internal data class ReviewRows(
    val scored: List<ReviewRow>,
    val advisory: List<ReviewRow>,
    val crossings: List<String>,
    val eventLabels: List<String> = emptyList(),
    val scoreRecommendation: String? = null,
    val canKeep: Boolean = false,
    val headline: String = "",
    val scoreLine: String? = null
) {
    val retakeAction = "Retake"

    @Deprecated("Use scoreRecommendation for the verdict or retakeAction for the button")
    val recommendation get() = scoreRecommendation ?: retakeAction
}

// Sensor takes have zero video observations. Legacy master baseline credit is not evidence.
// Keep the published analyzer result intact and show only the measured line in this view.
internal fun sensorReviewRows(review: TakeReview, originMs: Long): ReviewRows {
    val rows = reviewRows(review, originMs)
    val measured = !review.lineCheck.inconclusive && review.lineCheck.weight > 0
    val decision = if (review.lineCheck.passed) "Keep" else "Retake"
    return rows.copy(
        scored = rows.scored.map { row ->
            when {
                row.title == "Eyeline" -> row.copy(points = "", reason = "0 video frames sampled. Head direction was not measured.")
                row.title == "Framing" -> row.copy(points = "", reason = "0 video frames sampled. Subject size and position were not measured.")
                row.verdict == RuleVerdict.UNVERIFIED -> row.copy(points = "")
                else -> row
            }
        },
        headline = if (measured) "Continuity · Line only" else TakeReview.UNSCORED,
        scoreRecommendation = decision.takeIf { measured },
        scoreLine = if (measured) "${review.lineCheck.earnedPoints}/${review.lineCheck.weight} pts  ·  $decision" else null
    )
}

internal fun reviewRows(review: TakeReview, originMs: Long = 0L): ReviewRows {
    val score = review.scoreOrNull
    val recommendation = if (review.recommendRetake) "Retake" else "Keep"
    fun row(name: String, check: CheckOutcome): ReviewRow {
        val verdict = when {
            check.inconclusive -> RuleVerdict.UNVERIFIED
            check.passed -> RuleVerdict.PASS
            else -> RuleVerdict.FAIL
        }
        val points = if (score == null || check.weight == 0) "" else "${check.earnedPoints}/${check.weight} pts"
        return ReviewRow(name, verdict, check.reason, points, applicable = name != "Line" || check.weight > 0)
    }

    // The scorer grants wide masters baseline credit. This screen has no video evidence.
    fun vision(name: String, check: CheckOutcome) = if (check.inconclusive) row(name, check)
        else row(name, check).copy(verdict = RuleVerdict.UNVERIFIED,
            reason = "0 video frames sampled. Score baseline only: ${check.reason}")
    return ReviewRows(
        listOf(row("Line", review.lineCheck), vision("Eyeline", review.eyelineCheck), vision("Framing", review.framingCheck)),
        review.extraChecks.map { row(ruleName(it.checkName), it) },
        review.crossingEvents.map {
            String.format(Locale.US, "%.3f s – %.3f s  ·  %.2f m across",
                it.startMs / 1000.0, it.endMs / 1000.0, it.maxCrossDepthMeters)
        },
        review.crossingEvents.map {
            val status = if (review.intentionalCross) "Intentional" else "Not marked intentional"
            "${timerText(it.startMs - originMs, true)} – ${timerText(it.endMs - originMs, true)} · $status"
        },
        scoreRecommendation = recommendation.takeIf { score != null },
        canKeep = review.crossingEvents.isNotEmpty() && !review.intentionalCross,
        headline = if (score == null) TakeReview.UNSCORED else review.summaryHeadline,
        scoreLine = score?.let { "Score  $it/100  ·  $recommendation" }
    )
}
