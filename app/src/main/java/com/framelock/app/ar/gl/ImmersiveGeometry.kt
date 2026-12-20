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

internal enum class PlacementShape { STANDING, SEATED, PRODUCT }

/** A generic suggested figure at a user-selected floor mark, with illustrative dimensions. */
internal fun placementGeometry(anchor:FloorPoint,shape:PlacementShape,viewer:Vector3):List<Segment3> {
    val base=anchor.vector()
    val delta=viewer-base
    val facing=Vector3(delta.x,0.0,delta.z).unit() ?: Vector3(0.0,0.0,1.0)
    val right=Vector3(0.0,1.0,0.0).cross(facing)
    fun at(x:Double,y:Double,z:Double=0.0)=base+right*x+Vector3(0.0,y,0.0)+facing*z
    val segments=mutableListOf<Segment3>()
    fun join(a:Vector3,b:Vector3) { segments.add(Segment3(a,b)) }
    if(shape==PlacementShape.PRODUCT) {
        val bottom=listOf(at(-.25,0.0,-.25),at(.25,0.0,-.25),at(.25,0.0,.25),at(-.25,0.0,.25))
        val up=Vector3(0.0,.5,0.0)
        for(i in bottom.indices) {
            val a=bottom[i]; val b=bottom[(i+1)%4]
            join(a,b); join(a+up,b+up); join(a,a+up)
        }
        return segments
    }
    val seated=shape==PlacementShape.SEATED
    val shoulder=if(seated) .98 else 1.36
    val hip=if(seated) .48 else .83
    val head=shoulder+.23
    for(i in 0 until 16) {
        val a=i*2*PI/16; val b=(i+1)*2*PI/16
        join(at(.11*sin(a),head+.14*cos(a)),at(.11*sin(b),head+.14*cos(b)))
    }
    join(at(-.20,shoulder),at(.20,shoulder))
    for(sign in listOf(-1.0,1.0)) {
        join(at(sign*.20,shoulder),at(sign*.27,hip+.10))
        join(at(sign*.20,shoulder),at(sign*.14,hip))
        val knee=if(seated) at(sign*.14,.46,.35) else at(sign*.18,.45)
        join(at(sign*.14,hip),knee)
        join(knee,if(seated) at(sign*.16,.02,.35) else at(sign*.18,.02))
    }
    join(at(-.14,hip),at(.14,hip))
    return segments
}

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
