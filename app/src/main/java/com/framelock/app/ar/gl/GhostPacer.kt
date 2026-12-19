package com.framelock.app.ar.gl

import kotlin.math.abs
import kotlin.math.max

internal enum class PacerMode(val title: String) {
    CONSTANT("Constant speed"), FIXED("Fixed duration"), EASED("Ease in / out"),
    BEGINNER("Beginner follow"), MANUAL("Step rehearsal")
}

internal enum class PathAlignment { FOLLOWING, ADJUST, OFF_PATH }
internal data class PacerFrame(val fraction: Double, val target: Pose6, val cue: String,
    val observedFraction:Double,val crossTrackM:Double,val desiredSpeedMps:Double?,val alignment:PathAlignment)

/** Uses AR frame time; pauses rather than jumping over tracking gaps. */
internal class GhostPacer {
    private var previousNs: Long? = null
    private var elapsed = 0.0
    private var fraction = 0.0

    fun reset() { previousNs = null; elapsed = 0.0; fraction = 0.0 }
    fun step() { fraction = (fraction + .1).coerceAtMost(1.0) }

    fun update(path: CinematicPath, current: Pose6, observedProgress: Double, mode: PacerMode,
               seconds: Double, tolerance: Double): PacerFrame? {
        if (!current.tracked || current.source == PoseOrigin.PREDICTED) {
            previousNs = null
            return null
        }
        val last = previousNs
        val delta = last?.let { (current.timestampNs - it)/1e9 } ?: 0.0
        previousNs = current.timestampNs
        val dt = delta.takeIf { it in 0.0..0.25 } ?: 0.0
        val duration = if(mode == PacerMode.CONSTANT && path.length>.05) max(1.0,path.duration(.3)) else seconds.coerceIn(2.0,30.0)
        val (distance,cross) = path.nearest(current.position)
        val measured = if(path.length > .05) distance/path.length else observedProgress.coerceIn(0.0,1.0)
        val lag = fraction - measured
        if(mode != PacerMode.MANUAL) {
            val rate = if(mode == PacerMode.BEGINNER && (lag > .12 || cross > tolerance)) 0.0 else 1.0
            elapsed += dt*rate
            val t = (elapsed/duration).coerceIn(0.0,1.0)
            fraction = if(mode == PacerMode.EASED) t*t*(3-2*t) else t
        }
        val gap = measured-fraction
        val alignment=when {
            cross>tolerance -> PathAlignment.OFF_PATH
            cross>tolerance*.65 || abs(gap)>.12 -> PathAlignment.ADJUST
            else -> PathAlignment.FOLLOWING
        }
        val cue = when {
            cross > tolerance -> "Return to the path"
            gap > .12 && mode != PacerMode.MANUAL -> "Slow down"
            gap < -.12 -> "Follow the moving gate"
            fraction >= 1.0 && abs(gap) <= .12 -> "Hold at the end gate"
            mode == PacerMode.MANUAL -> "Match the gate, then advance"
            else -> "Follow the moving gate"
        }
        val t=(elapsed/duration).coerceIn(0.0,1.0)
        val speed=if(mode==PacerMode.MANUAL || path.length<=.05) null else when {
            fraction>=1.0 -> 0.0
            mode==PacerMode.BEGINNER && (lag>.12 || cross>tolerance) -> 0.0
            mode==PacerMode.EASED -> path.length/duration*6*t*(1-t)
            else -> path.length/duration
        }
        return PacerFrame(fraction,path.at(fraction),cue,measured,cross,speed,alignment)
    }
}

/** Instructional width, widened for unknown precision. Not a measurement or obstacle clearance. */
internal fun corridorRadius(uncertaintyM: Double?, distanceM: Double?, depth: Boolean): Double {
    val base = if(depth) .22 else .30
    val distanceAllowance = (distanceM ?: 0.0).coerceIn(0.0,8.0)*.025
    val uncertainty = uncertaintyM?.takeIf { it.isFinite() && it >= 0 } ?: .12
    return (base + distanceAllowance + uncertainty).coerceAtMost(1.5)
}
