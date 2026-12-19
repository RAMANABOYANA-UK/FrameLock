package com.framelock.app

import com.framelock.core.model.LineState
import com.framelock.core.model.TrackingState
import com.framelock.core.continuity.TakeAnalysisConfig

internal enum class LineWarning(val color: Int, val label: String) {
    GREEN(0xFF68F6BA.toInt(), "Safe side"),
    AMBER(0xFFFFCD61.toInt(), "Near line"),
    RED(0xFFFF6F65.toInt(), "Line crossed"),
    PLANNED(0xFF9DCBFF.toInt(), "Intentional"),
    GREY(0xFFD0D6DE.toInt(), "No tracking")
}

internal fun lineWarning(state: LineState?, tracking: TrackingState?): LineWarning {
    if (tracking != TrackingState.TRACKING) return LineWarning.GREY
    return when (state) {
        LineState.SAFE -> LineWarning.GREEN
        LineState.APPROACHING_LINE -> LineWarning.AMBER
        LineState.CROSSED_LINE -> LineWarning.RED
        LineState.INTENTIONAL_CROSS -> LineWarning.PLANNED
        else -> LineWarning.GREY
    }
}

/** The core monitor supplies spatial hysteresis. Use the review thresholds for entering red. */
internal class CrossingFeedback(private val limits: TakeAnalysisConfig = TakeAnalysisConfig()) {
    private var firstAcross: Long? = null
    private var lastTime: Long? = null
    private var confirmed = false
    private var alerted = false
    var vibrate = false
        private set

    fun update(raw: LineWarning, time: Long?, signedMetres: Double?): LineWarning {
        vibrate = false
        val previous = lastTime
        lastTime = time
        if (time == null || signedMetres == null || !signedMetres.isFinite() || raw == LineWarning.GREY) {
            confirmed = false
            firstAcross = null
            return LineWarning.GREY
        }
        if (raw != LineWarning.RED) {
            confirmed = false
            alerted = false
            firstAcross = null
            return raw
        }
        if (previous != null && (time < previous || time - previous > 500)) {
            confirmed = false
            firstAcross = null
        }
        if (!confirmed) {
            if (signedMetres >= -limits.crossingToleranceMeters) {
                firstAcross = null
                return LineWarning.AMBER
            }
            val start = firstAcross ?: time.also { firstAcross = it }
            if (time - start < limits.minCrossingDurationMs) return LineWarning.AMBER
            confirmed = true
        }
        vibrate = !alerted
        alerted = true
        return LineWarning.RED
    }
}
