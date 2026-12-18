package com.framelock.app

import com.framelock.core.model.LineState
import com.framelock.core.model.TrackingState

internal enum class LineWarning(val color: Int, val label: String) {
    GREEN(0xFF42D681.toInt(), "Safe"),
    AMBER(0xFFFFBA32.toInt(), "Near the line"),
    RED(0xFFFF5252.toInt(), "Crossed"),
    GREY(0xFFB0B5BC.toInt(), "Unknown")
}

internal fun lineWarning(state: LineState?, tracking: TrackingState?): LineWarning {
    if (tracking != TrackingState.TRACKING) return LineWarning.GREY
    return when (state) {
        LineState.SAFE -> LineWarning.GREEN
        LineState.APPROACHING_LINE -> LineWarning.AMBER
        LineState.CROSSED_LINE -> LineWarning.RED
        else -> LineWarning.GREY
    }
}
