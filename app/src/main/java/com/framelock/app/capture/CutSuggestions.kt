package com.framelock.app.capture

import com.framelock.core.model.ShotPlan
import com.framelock.core.model.ShotSize
import com.framelock.core.continuity.ThirtyDegreeRule
import com.framelock.core.model.FrameVisionObservation
import kotlin.math.abs

internal data class CutSuggestion(val title: String, val reason: String)

internal fun faceCutSuggestion(previous: FrameVisionObservation?, next: FrameVisionObservation?): CutSuggestion {
    if (previous?.faceDetected != true || next?.faceDetected != true)
        return CutSuggestion("Face framing not verified", "One visible face is required in both edge frames.")
    val a = previous.faceHeightRatio
    val b = next.faceHeightRatio
    if (a == null || b == null || a !in 0.0..1.0 || b !in 0.0..1.0)
        return CutSuggestion("Face framing not verified", "Face size evidence is incomplete.")
    val size = (abs(a - b) * 100).toInt()
    val yaw = previous.headYawDegrees?.let { from -> next.headYawDegrees?.let { to ->
        abs(from - to).takeIf { it.isFinite() }?.toInt()
    } }
    return CutSuggestion("Face framing comparison",
        "Face height differs by $size percentage points. " +
            (yaw?.let { "Estimated head yaw differs by $it degrees. " } ?: "Head yaw not verified. ") +
            "Review whether this is intentional. Identity is unverified.")
}

internal fun cutSuggestions(previous: ShotPlan?, next: ShotPlan?): List<CutSuggestion> {
    if (previous == null || next == null) return listOf(CutSuggestion("Not verified", "Both shot plans are needed."))
    val advice = mutableListOf<CutSuggestion>()
    if (previous.shotSize == next.shotSize && previous.subject == next.subject) {
        advice += CutSuggestion("Try changing the framing",
            "Both planned shots use the same size and subject. Consider a wider or closer shot, or moving around the subject by at least ${ThirtyDegreeRule.MIN_DEGREES.toInt()}°.")
    }
    if (previous.shotSize == ShotSize.WIDE && next.shotSize == ShotSize.CLOSE_UP) {
        advice += CutSuggestion("Planned contrast", "A wide view followed by a close-up can emphasize a detail.")
    }
    advice += CutSuggestion("Not verified", "Camera side, actual shot size, camera angle, subject position, screen direction, composition and appearance need shared spatial or visual evidence.")
    return advice
}

/** A brightness discontinuity is evidence about the image, not subject identity or lighting intent. */
internal fun exposureCutSuggestion(previousLuma: Double?, nextLuma: Double?): CutSuggestion {
    if (previousLuma == null || nextLuma == null || !previousLuma.isFinite() || !nextLuma.isFinite() ||
        previousLuma !in 0.0..1.0 || nextLuma !in 0.0..1.0)
        return CutSuggestion("Appearance not verified", "Both edge frames are needed to compare brightness.")
    val difference = kotlin.math.abs(previousLuma - nextLuma)
    val percent = (difference * 100).toInt()
    return if (difference >= 0.20) CutSuggestion("Visible brightness change",
        "Average frame brightness changes by $percent percentage points. Check whether the cut looks intentional.")
    else CutSuggestion("Brightness comparison", "Average frame brightness differs by $percent percentage points; subject appearance is still not verified.")
}
