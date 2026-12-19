package com.framelock.app.ar.gl

import kotlin.math.*

internal enum class DockAxis { LATERAL, HEIGHT, DEPTH, YAW, PITCH, ROLL, CENTER }

/** Compare errors in units of their instructional tolerances. These are not calibrated accuracy bounds. */
internal fun dominantDockAxis(error: DockError): DockAxis {
    val position = listOf(abs(error.local.x), abs(error.local.y), abs(error.local.z))
    val index = position.indices.maxBy { position[it] }
    if (position[index] > .08) return listOf(DockAxis.LATERAL, DockAxis.HEIGHT, DockAxis.DEPTH)[index]
    val angles = listOf(abs(error.yawRad), abs(error.pitchRad), abs(error.rollRad))
    val rotation = angles.indices.maxBy { angles[it] }
    return if (angles[rotation] > Math.toRadians(3.0))
        listOf(DockAxis.YAW, DockAxis.PITCH, DockAxis.ROLL)[rotation] else DockAxis.CENTER
}

internal data class TunnelRing(val points: List<Vector3>, val fraction: Double)

/** A sampled optical-center corridor. Its radius is instructional, never a clearance estimate. */
internal fun movementTunnel(path: List<GuidePose>, radius: Double = .25): List<TunnelRing> {
    require(radius.isFinite() && radius > 0)
    if (path.size < 2) return emptyList()
    val curve = CinematicPath(path.map { it.spatial() })
    if (curve.length < .05) return emptyList()
    val count = ceil(curve.length / .18).toInt().coerceIn(2, 24)
    return (0..count).mapNotNull { i ->
        val t = i.toDouble() / count
        val center = curve.at(t).position
        val tangent = (curve.at((t+.01).coerceAtMost(1.0)).position -
            curve.at((t-.01).coerceAtLeast(0.0)).position).unit() ?: return@mapNotNull null
        val reference = if (abs(tangent.y) > .9) Vector3(1.0,0.0,0.0) else Vector3(0.0,1.0,0.0)
        val right = tangent.cross(reference).unit() ?: return@mapNotNull null
        val up = right.cross(tangent)
        TunnelRing((0 until 8).map { n ->
            val angle = 2 * PI * n / 8
            center + (right*cos(angle) + up*sin(angle))*radius
        }, t)
    }
}
