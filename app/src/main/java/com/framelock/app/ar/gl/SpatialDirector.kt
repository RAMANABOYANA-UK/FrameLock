package com.framelock.app.ar.gl

import com.framelock.core.model.*
import kotlin.math.*

internal data class GuidePose(val x: Double, val y: Double, val z: Double, val yaw: Double, val pitch: Double) {
    fun forward(distance: Double) = copy(x = x + sin(yaw)*distance, z = z - cos(yaw)*distance)
    fun distance(other: GuidePose) = hypot(hypot(x-other.x,z-other.z),y-other.y)
    fun point() = FloorPoint(Vec2(x,z),y.toFloat())
}

internal fun CameraPose.guide() = GuidePose(x,heightM,z,yawRad,pitchRad)
internal fun wrapAngle(angle: Double) = atan2(sin(angle),cos(angle))
internal data class Route(val path: List<GuidePose>, val goal: GuidePose, val progress: Double, val hint: String, val sightLine: List<GuidePose> = emptyList(),
    val traveled:List<GuidePose> = emptyList(), val deviating:Boolean=false, val pivot:Vec2?=null, val aligned:Boolean=false,
    val rig:Pose6?=null, val subjectTarget:Vector3?=null, val sceneAnchors:List<Vector3> = emptyList(),
    val opticalPath: List<GuidePose> = path, val corridorRadius: Double = .25,
    val pacerFraction: Double? = null)

internal fun route(id: String, start: GuidePose, now: GuidePose, subject: Vec2?, override: GuidePose? = null, sweep:Double=PI/4, swept:Double?=null,
                   pathScale:Double=1.0): Route? {
    val dx = now.x-start.x
    val dz = now.z-start.z
    val forward = dx*sin(start.yaw)-dz*cos(start.yaw)
    val sideways = dx*cos(start.yaw)+dz*sin(start.yaw)
    val orbit = id=="arc" || id=="orbit"
    val scale=pathScale.coerceIn(.25,1.0)
    val turn = (if(orbit) sweep else PI/4)*scale
    var correction: String? = null
    val path: List<GuidePose>
    val goal: GuidePose
    val progress: Double
    val steps=if(orbit) max(24,(turn*16).roundToInt()) else 24
    fun samples(block: (Double) -> GuidePose) = (0..steps).map { block(it.toDouble()/steps) }
    when {
        override != null -> {
            goal = override
            path = listOf(start,goal)
            progress = 1-now.distance(goal)/max(.15,start.distance(goal))
        }
        id in listOf("arc","orbit") -> {
            val center = subject ?: return null
            val radius = hypot(start.x-center.x,start.z-center.z)
            if (radius < .5) return null
            val initial = atan2(start.x-center.x,start.z-center.z)
            path = samples {
                val a = initial + turn*it
                start.copy(x=center.x+radius*sin(a),z=center.z+radius*cos(a),yaw=-a)
            }
            goal = path.last()
            val angle = atan2(now.x-center.x,now.z-center.z)
            progress = (swept ?: wrapAngle(angle-initial))/turn
            val error = hypot(now.x-center.x,now.z-center.z)-radius
            correction = when {
                abs(error) > .2 -> if (error > 0) "Move closer to the subject" else "Increase your distance"
                abs(wrapAngle(now.yaw+angle)) > .16 -> "Turn toward the marked subject"
                else -> null
            }
        }
        id == "pan" || id == "tilt" || id=="whip_pan" -> {
            val pan = id != "tilt"
            fun rotated(t: Double) = if (pan) start.copy(yaw=start.yaw+turn*t)
                else start.copy(pitch=start.pitch+turn*t)
            goal = rotated(1.0)
            progress = if (pan) wrapAngle(now.yaw-start.yaw)/turn else (now.pitch-start.pitch)/turn
            path = samples {
                val p = rotated(it)
                p.forward(1.25*cos(p.pitch)).copy(y=start.y+1.25*sin(p.pitch))
            }
            if (now.distance(start) > .15) correction = "Rotate from your starting position"
        }
        else -> {
            val direction = if (id in listOf("dolly_out","pull_out")) -1 else 1
            val lateral = id == "tracking" || id=="truck"
            val up = id == "pedestal"
            val length = (if (direction < 0 || subject == null) 1.0 else
                (hypot(start.x-subject.x,start.z-subject.z)-.65).coerceIn(0.0,1.0))*scale
            if (!up && !lateral && length < .2 && id in listOf("dolly","dolly_in","push_in")) return null
            path = samples { t -> when {
                up -> start.copy(y=start.y+.45*t*scale)
                lateral -> start.copy(x=start.x+cos(start.yaw)*t*scale,z=start.z+sin(start.yaw)*t*scale)
                id in listOf("dolly","dolly_in","push_in","dolly_out","pull_out") -> start.forward(direction*t*length)
                else -> start
            } }
            goal = path.last()
            progress = when {
                up -> (now.y-start.y)/(.45*scale)
                lateral -> sideways/scale
                goal == start -> 1-now.distance(start)
                else -> forward*direction/length
            }
            if (abs(if (lateral) forward else sideways) > .15 || (up && abs(forward)>.15)) correction = "Return to the marked path"
        }
    }
    val yaw = wrapAngle(goal.yaw-now.yaw)
    val pitch = goal.pitch-now.pitch
    val lateralError = (goal.x-now.x)*cos(now.yaw)+(goal.z-now.z)*sin(now.yaw)
    val hint = when {
        correction != null -> correction
        id in listOf("dolly_out","pull_out") && progress < .9 -> "Check behind you before stepping back"
        id in listOf("arc","orbit") && progress < .99 -> "Follow the curve to the right"
        abs(yaw) > .12 -> if (yaw > 0) "Turn right" else "Turn left"
        abs(pitch) > .12 -> if (pitch > 0) "Tilt upward" else "Tilt downward"
        abs(now.y-goal.y) > .12 -> if (goal.y > now.y) "Raise the phone" else "Lower the phone"
        abs(lateralError) > .12 -> if (lateralError > 0) "Move slightly right" else "Move slightly left"
        now.distance(goal) > .16 -> if ((goal.x-now.x)*sin(now.yaw)-(goal.z-now.z)*cos(now.yaw)>0) "Move forward if clear" else "Check behind you before stepping back"
        else -> "Ready to capture"
    }
    // Keep an eye-level rail visible even when the actual floor path starts behind the lens.
    val rail = when (id) {
        "pedestal", "tracking","truck", "dolly_out", "pull_out" -> path.map { it.forward(1.65) }
        else -> emptyList()
    }
    return Route(path,goal,progress.coerceIn(0.0,1.0),hint,rail,deviating=correction!=null || (!orbit && id !in listOf("pan","tilt","whip_pan") && abs(yaw)>.16),
        pivot=subject.takeIf { orbit }, aligned=hint=="Ready to capture",
        opticalPath=if (id in listOf("pan","tilt","whip_pan")) listOf(start,goal) else path)
}


// OpenGL column-major clip coordinates. Let GL clip partial geometry at screen edges.
internal fun GuidePose.inFront(matrix: FloatArray): Boolean {
    val w = matrix[3]*x + matrix[7]*y + matrix[11]*z + matrix[15]
    return w.isFinite() && w > 0.0
}

internal fun validLock(master: String?, active: String, tracking: Boolean) =
    tracking && active.isNotBlank() && master == active


internal class Travel {
    private val points=ArrayDeque<GuidePose>()
    private var previous:Double?=null
    private var radians=0.0
    fun clear() { points.clear(); previous=null; radians=0.0 }
    fun add(now:GuidePose,center:Vec2?,start:GuidePose):Double? {
        if(points.lastOrNull()?.distance(now)?.let { it>.035 }!=false) {
            if(points.size>=100) points.removeFirst()
            points.add(now)
        }
        if(center==null) return null
        val angle=atan2(now.x-center.x,now.z-center.z)
        val last=previous ?: atan2(start.x-center.x,start.z-center.z)
        radians+=wrapAngle(angle-last)
        previous=angle
        return radians
    }
    fun snapshot()=points.toList()
}
