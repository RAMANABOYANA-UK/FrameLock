package com.framelock.app.ar.gl

import com.framelock.core.continuity.ActionLine
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.LegalSide
import com.framelock.core.model.Vec2
import kotlin.math.abs

internal data class FloorPoint(val position: Vec2, val y: Float) {
    fun shifted(dx: Double, dz: Double) = FloorPoint(Vec2(position.x + dx, position.z + dz), y)
}

internal data class FloorAnchors(val a: FloorPoint, val b: FloorPoint?)

internal data class FloorScene(val anchors: FloorAnchors?, val target: Vec2?, val legal: LegalSide?, val route: Route? = null,
    val lightMarks: List<com.framelock.app.vision.SpatialLightMark> = emptyList(), val placements:List<PlacementShape> = emptyList())

// Triangle strip order. The two edges run from A to B, preserving both anchor elevations.
internal data class FloorQuad(val a0: FloorPoint, val b0: FloorPoint, val a1: FloorPoint, val b1: FloorPoint)

internal fun square(center: FloorPoint, radius: Double) = FloorQuad(
    center.shifted(-radius, -radius), center.shifted(radius, -radius),
    center.shifted(-radius, radius), center.shifted(radius, radius)
)

internal data class FloorAxis(val strip: FloorQuad, val glow: FloorQuad, val noGo: FloorQuad?, val fade: Float)

internal fun floorAxis(a: FloorPoint, b: FloorPoint, camera: Vec2, legal: LegalSide?): FloorAxis? {
    val setup = ActorSetup(actorA = a.position, actorB = b.position)
    val distance = ActionLine.signedDistanceFromAxis(setup, camera) ?: return null
    val length = ActionLine.axisLengthMeters(setup)
    // Positive offsets go RIGHT in the same XZ convention as ActionLine.
    val nx = (a.position.z - b.position.z) / length
    val nz = (b.position.x - a.position.x) / length
    fun band(start: Double, end: Double) = FloorQuad(
        a.shifted(nx * start, nz * start), b.shifted(nx * start, nz * start),
        a.shifted(nx * end, nz * end), b.shifted(nx * end, nz * end)
    )
    val noGo = when (legal) {
        LegalSide.RIGHT -> band(0.0, -3.0)
        LegalSide.LEFT -> band(0.0, 3.0)
        else -> null
    }
    return FloorAxis(band(-0.03, 0.03), band(-0.12, 0.12), noGo,
        (1.0 - abs(distance)).coerceIn(0.0, 1.0).toFloat())
}
