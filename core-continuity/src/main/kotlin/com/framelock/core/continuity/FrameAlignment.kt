package com.framelock.core.continuity

import com.framelock.core.model.SpatialCamera
import com.framelock.core.model.TrackingState
import com.framelock.core.model.FrameSubject
import kotlin.math.*

data class SpatialError(val translation: List<Double>, val rotationDegrees: List<Double>) {
    val metres get() = sqrt(translation.sumOf { it * it })
    val degrees get() = sqrt(rotationDegrees.sumOf { it * it })
}

private fun unit(q: List<Double>): DoubleArray? {
    if (q.size != 4 || q.any { !it.isFinite() }) return null
    val n = sqrt(q.sumOf { it * it })
    return if (n > 0.001) DoubleArray(4) { q[it] / n } else null
}
private fun conjugate(q: DoubleArray) = doubleArrayOf(-q[0], -q[1], -q[2], q[3])
private fun multiply(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
    a[3]*b[0]+a[0]*b[3]+a[1]*b[2]-a[2]*b[1],
    a[3]*b[1]-a[0]*b[2]+a[1]*b[3]+a[2]*b[0],
    a[3]*b[2]+a[0]*b[1]-a[1]*b[0]+a[2]*b[3],
    a[3]*b[3]-a[0]*b[0]-a[1]*b[1]-a[2]*b[2]
)

fun spatialError(reference: SpatialCamera?, live: SpatialCamera?): SpatialError? {
    if (reference == null || live == null || reference.sessionId.isBlank() ||
        reference.sessionId != live.sessionId ||
        reference.tracking != TrackingState.TRACKING || live.tracking != TrackingState.TRACKING) return null
    if (reference.position.size != 3 || live.position.size != 3 ||
        (reference.position + live.position).any { !it.isFinite() }) return null
    val r = unit(reference.quaternion) ?: return null
    val c = unit(live.quaternion) ?: return null
    val delta = DoubleArray(4) { if (it < 3) reference.position[it] - live.position[it] else 0.0 }
    val local = multiply(multiply(conjugate(c), delta), c)
    val q = multiply(conjugate(c), r)
    if (q[3] < 0) for (i in q.indices) q[i] = -q[i]
    val length = sqrt(q.take(3).sumOf { it * it })
    val angle = 2 * atan2(length, q[3]) * 180 / PI
    return SpatialError(local.take(3), q.take(3).map { if (length < 1e-9) 0.0 else it * angle / length })
}

data class VisualAlignment(val dx: Double, val dy: Double, val scale: Double, val rotationDegrees: Double,
                           val matches: Int, val inliers: Int, val coverage: Double, val reprojection: Double) {
    val quality get() = inliers >= 10 && inliers.toDouble()/matches.coerceAtLeast(1) >= 0.55 &&
        coverage >= 0.12 && reprojection <= 0.025 && scale in 0.6..1.6
    val error get() = maxOf(hypot(dx, dy) / 0.06, abs(ln(scale)) / 0.10, abs(rotationDegrees) / 7)
}

data class FrameAlignment(val score: Int?, val confidence: String, val mode: String, val instruction: String,
                          val withinTolerance: Boolean)

data class SubjectAlignment(val centreError: Double, val scaleError: Double) {
    val error get() = max(centreError/0.06,scaleError/0.10)
}

fun subjectAlignment(box: FrameSubject, width: Int, height: Int, reference: List<FrameFeature>,
                     live: List<FrameFeature>): SubjectAlignment? {
    if(!box.valid() || width<=0 || height<=0) return null
    val side=max(width,height).toDouble()
    val w=width/side; val h=height/side
    val left=(box.left-0.5)*w; val right=(box.right-0.5)*w
    val top=(box.top-0.5)*h; val bottom=(box.bottom-0.5)*h
    val local=reference.filter { it.x in left..right && it.y in top..bottom }
    val transform=FrameFeatures.match(local,live,(right-left)*(bottom-top)) ?: return null
    val x=(left+right)/2; val y=(top+bottom)/2
    val angle=transform.rotationDegrees*PI/180
    val a=cos(angle)*transform.scale; val b=sin(angle)*transform.scale
    return SubjectAlignment(hypot((a*x-b*y+transform.dx-x)/w,(b*x+a*y+transform.dy-y)/h),
        abs(ln(transform.scale)))
}

fun frameAlignment(spatial: SpatialError?, visual: VisualAlignment?, subject: SubjectAlignment? = null): FrameAlignment {
    val v = visual?.takeIf { it.quality }
    val mode = when {
        spatial != null && v != null -> "Spatial + visual"
        spatial != null -> "Spatial only"
        else -> "Visual"
    }
    if (spatial == null && v == null) return FrameAlignment(null, "Insufficient", mode,
        "Reference scene not recognized. Improve lighting or steady the phone.", false)
    val position = spatial?.metres?.div(0.05)
    val rotation = spatial?.degrees?.div(4)
    val components = listOfNotNull(position?.let { 30 to it }, rotation?.let { 20 to it }, v?.let { 30 to it.error },
        subject?.let { 20 to it.error })
    val score = (100 * components.sumOf { (weight, error) -> weight * exp(-0.20 * error * error) } /
        components.sumOf { it.first }).roundToInt().coerceIn(0,100)
    val spatialGood = spatial == null || (position!! <= 1 && rotation!! <= 1)
    val visualGood = v == null || v.error <= 1
    if (spatial != null && v != null && spatialGood && !visualGood)
        return FrameAlignment(score, "Mixed", mode, "Scene differs from reference. Align visible details.", false)
    val instruction = when {
        spatial != null && !spatialGood -> {
            val t = spatial.translation
            val r = spatial.rotationDegrees
            if (position!! >= rotation!!) {
                val axis = t.indices.maxBy { abs(t[it]) }
                val direction = when (axis) { 0 -> if (t[axis]>0) "right" else "left"
                    1 -> if(t[axis]>0) "up" else "down"
                    else -> if(t[axis]>0) "backward" else "forward" }
                "Move ${(abs(t[axis])*100).roundToInt()} cm $direction"
            } else {
                val axis = r.indices.maxBy { abs(r[it]) }
                val direction = when(axis) { 0 -> if(r[axis]>0) "Tilt up" else "Tilt down"
                    1 -> if(r[axis]>0) "Turn left" else "Turn right"
                    else -> if(r[axis]>0) "Rotate counterclockwise" else "Rotate clockwise" }
                "$direction ${abs(r[axis]).roundToInt()}°"
            }
        }
        subject != null && subject.error > 1 -> "Align the marked subject region with the ghost"
        !visualGood -> {
            val errors = listOf(hypot(v!!.dx, v.dy)/0.06, abs(ln(v.scale))/0.10, abs(v.rotationDegrees)/7)
            when(errors.indices.maxBy { errors[it] }) {
                0 -> "Align visible details with the ghost"
                1 -> "Match the size of reference details"
                else -> "Match the reference image rotation"
            }
        }
        else -> "Frame aligned"
    }
    return FrameAlignment(score, if(v != null && spatial != null) "High" else "Limited", mode, instruction,
        spatialGood && visualGood && (subject == null || subject.error <= 1))
}

/** Require sustained alignment and repeated correction before changing the displayed message. */
class AlignmentStability {
    private var goodSince: Long? = null
    private var pending: String? = null
    private var repeats = 0
    private var displayed = ""
    private var lastMs: Long? = null
    fun update(result: FrameAlignment, ms: Long): FrameAlignment {
        if (lastMs?.let { ms < it || ms-it > 1000 } == true) {
            goodSince=null
            pending=null
            repeats=0
            displayed=""
        }
        lastMs=ms
        if (result.score == null) {
            goodSince = null
            pending = null
            repeats = 0
            displayed = ""
            return result
        }
        if (result.withinTolerance) {
            if (goodSince == null) goodSince = ms
            val stable = ms - goodSince!! >= 600
            return result.copy(withinTolerance = stable, instruction = if(stable) {
                if(result.mode == "Spatial only") "Pose aligned · visual unverified" else "Frame aligned"
            } else "Hold steady")
        }
        goodSince = null
        if (pending == result.instruction) repeats++ else { pending = result.instruction; repeats = 1 }
        if (repeats >= 2 || displayed.isEmpty()) displayed = result.instruction
        return result.copy(instruction = displayed)
    }
}
