package com.framelock.app

import com.framelock.core.model.LineState
import com.framelock.core.model.TrackingState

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
