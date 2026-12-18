package com.framelock.app

import com.framelock.core.model.*

internal const val WAITING = "Waiting for tracking / lock"
internal const val GUIDE_ONLY = "Guidance only, not measured by the app"

internal data class ShotPanelModel(
    val title: String,
    val description: String,
    val steps: String,
    val badge: String,
    val live: Boolean
) {
    fun badgeColor(measuring: Boolean): Int = when {
        live && measuring -> LineWarning.GREEN.color
        badge == "GUIDE" -> 0xFF75BFFF.toInt()
        else -> LineWarning.GREY.color
    }
}

internal fun shotPanelModel(shot: ShotPlan, entry: ShotType?): ShotPanelModel {
    val badge = when (entry?.guidanceLevel) {
        GuidanceLevel.LIVE -> "LIVE"
        GuidanceLevel.FRAMING_GUIDE -> "GUIDE"
        GuidanceLevel.REFERENCE -> "REFERENCE"
        null -> "UNAVAILABLE"
    }
    return ShotPanelModel(
        "Shot ${shot.shotNumber} · ${entry?.name ?: shot.title}",
        entry?.description ?: "Shot library unavailable",
        entry?.howToShoot?.mapIndexed { i, step -> "${i + 1}. $step" }?.joinToString("\n").orEmpty(),
        badge, entry?.guidanceLevel == GuidanceLevel.LIVE
    )
}

internal class RefreshGate {
    private var nextMs = 0L
    fun delayMs(now: Long) = (nextMs - now).coerceAtLeast(0L)
    fun rendered(now: Long) { nextMs = now + 200L }
}

internal fun timerText(elapsedMs: Long, tenths: Boolean = false): String {
    val ms = elapsedMs.coerceAtLeast(0L)
    val seconds = ms / 1000
    val time = "%02d:%02d".format(java.util.Locale.US, seconds / 60, seconds % 60)
    return if (tenths) "$time.${ms % 1000 / 100}" else time
}
