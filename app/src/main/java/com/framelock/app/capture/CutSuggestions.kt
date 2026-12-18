package com.framelock.app.capture

import com.framelock.core.model.ShotPlan
import com.framelock.core.model.ShotSize
import com.framelock.core.continuity.ThirtyDegreeRule

internal data class CutSuggestion(val title: String, val reason: String)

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
