package com.framelock.app

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import java.util.Locale

/** Only transitions observed on a pose are timestamped. Never synthesize events on UI redraw. */
internal class TakeTimeline {
    private var startMs: Long? = null
    private var endMs = 0L
    private var count = 0
    private var tracked = 0
    private var previous: String? = null
    private val transitions = mutableListOf<String>()

    fun sample(pose: CameraPose, warning: LineWarning?) {
        count++
        val start = startMs ?: pose.timestampMs.also { startMs = it }
        endMs = pose.timestampMs
        val good = pose.trackingState == TrackingState.TRACKING
        if (good) tracked++
        val message = when {
            !good -> "Tracking lost"
            warning == LineWarning.AMBER -> "Approaching action line"
            warning == LineWarning.RED -> "Sustained crossing"
            warning == LineWarning.GREEN -> "Legal side"
            else -> "Tracking"
        }
        if (message != previous) {
            val ms = (endMs - start).coerceAtLeast(0)
            transitions += String.format(Locale.US, "%s.%03d  ·  %s", timerText(ms), ms % 1000, message)
            previous = message
        }
    }

    val summary get() = "Pose span ${timerText(endMs - (startMs ?: endMs), true)}  ·  $tracked/$count tracked"
    val events: List<String> get() = transitions
    val origin get() = startMs ?: 0L
}
