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
internal data class Route(val path: List<GuidePose>, val goal: GuidePose, val progress: Double, val hint: String, val sightLine: List<GuidePose> = emptyList())

internal fun route(id: String, start: GuidePose, now: GuidePose, subject: Vec2?, override: GuidePose? = null): Route? {
    val dx = now.x-start.x
    val dz = now.z-start.z
    val forward = dx*sin(start.yaw)-dz*cos(start.yaw)
    val sideways = dx*cos(start.yaw)+dz*sin(start.yaw)
    val turn = PI/4
    var correction: String? = null
    val path: List<GuidePose>
    val goal: GuidePose
    val progress: Double
    fun samples(block: (Double) -> GuidePose) = (0..24).map { block(it/24.0) }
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
            progress = wrapAngle(angle-initial)/turn
            val error = hypot(now.x-center.x,now.z-center.z)-radius
            correction = when {
                abs(error) > .2 -> if (error > 0) "Move closer to the subject" else "Increase your distance"
                abs(wrapAngle(now.yaw+angle)) > .16 -> "Turn toward the marked subject"
                else -> null
            }
        }
        id == "pan" || id == "tilt" -> {
            val pan = id == "pan"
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
            val lateral = id == "tracking"
            val up = id == "pedestal"
            val length = if (direction < 0 || subject == null) 1.0 else
                (hypot(start.x-subject.x,start.z-subject.z)-.65).coerceIn(0.0,1.0)
            if (!up && !lateral && length < .2 && id in listOf("dolly","dolly_in","push_in")) return null
            path = samples { t -> when {
                up -> start.copy(y=start.y+.45*t)
                lateral -> start.copy(x=start.x+cos(start.yaw)*t,z=start.z+sin(start.yaw)*t)
                id in listOf("dolly","dolly_in","push_in","dolly_out","pull_out") -> start.forward(direction*t*length)
                else -> start
            } }
            goal = path.last()
            progress = when {
                up -> (now.y-start.y)/.45
                lateral -> sideways
                goal == start -> 1-now.distance(start)
                else -> forward*direction/length
            }
            if (abs(if (lateral) forward else sideways) > .15) correction = "Return to the marked path"
        }
    }
    val yaw = wrapAngle(goal.yaw-now.yaw)
    val pitch = goal.pitch-now.pitch
    val lateralError = (goal.x-now.x)*cos(now.yaw)+(goal.z-now.z)*sin(now.yaw)
    val hint = when {
        correction != null -> correction
        id in listOf("dolly_out","pull_out") && progress < .9 -> "Check behind you before stepping back"
        id in listOf("arc","orbit") && progress < .9 -> "Follow the curve to the right"
        abs(yaw) > .12 -> if (yaw > 0) "Turn right" else "Turn left"
        abs(pitch) > .12 -> if (pitch > 0) "Tilt upward" else "Tilt downward"
        abs(now.y-goal.y) > .12 -> if (goal.y > now.y) "Raise the phone" else "Lower the phone"
        abs(lateralError) > .12 -> if (lateralError > 0) "Move slightly right" else "Move slightly left"
        now.distance(goal) > .16 -> if ((goal.x-now.x)*sin(now.yaw)-(goal.z-now.z)*cos(now.yaw)>0) "Move forward if clear" else "Check behind you before stepping back"
        else -> "Ready to capture"
    }
    // Keep an eye-level rail visible even when the actual floor path starts behind the lens.
    val rail = when (id) {
        "pedestal", "tracking", "dolly_out", "pull_out" -> path.map { it.forward(1.65) }
        else -> emptyList()
    }
    return Route(path,goal,progress.coerceIn(0.0,1.0),hint,rail)
}


// OpenGL column-major clip coordinates. Let GL clip partial geometry at screen edges.
internal fun GuidePose.inFront(matrix: FloatArray): Boolean {
    val w = matrix[3]*x + matrix[7]*y + matrix[11]*z + matrix[15]
    return w.isFinite() && w > 0.0
}

internal fun validLock(master: String?, active: String, tracking: Boolean) =
    tracking && active.isNotBlank() && master == active
