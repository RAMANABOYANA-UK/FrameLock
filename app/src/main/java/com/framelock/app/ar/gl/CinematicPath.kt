package com.framelock.app.ar.gl

import kotlin.math.*

internal enum class Pacing { CONSTANT, SMOOTH }

/** Distance parameterization of sampled geometry. Position is in metres and duration in seconds. */
internal class CinematicPath(private val points:List<Pose6>) {
    init { require(points.size>=2) }
    private val cumulative=DoubleArray(points.size)
    init {
        for(i in 1..points.lastIndex) cumulative[i]=cumulative[i-1]+(points[i].position-points[i-1].position).length()
    }
    val length get()=cumulative.last()
    fun duration(speed:Double):Double { require(speed>0); return length/speed }
    fun at(fraction:Double):Pose6 {
        val f=fraction.coerceIn(0.0,1.0)
        if(length<1e-8) return points.first().copy(rotation=points.first().rotation.interpolate(points.last().rotation,f))
        val distance=length*f
        val i=(cumulative.indexOfFirst { it>=distance }.coerceAtLeast(1))
        val width=cumulative[i]-cumulative[i-1]
        val t=if(width>0) (distance-cumulative[i-1])/width else 0.0
        val a=points[i-1]; val b=points[i]
        return a.copy(position=a.position+(b.position-a.position)*t,rotation=a.rotation.interpolate(b.rotation,t))
    }
    fun timed(elapsed:Double,duration:Double,profile:Pacing):Pose6 {
        require(duration>0)
        val f=(elapsed/duration).coerceIn(0.0,1.0)
        return at(if(profile==Pacing.SMOOTH) f*f*(3-2*f) else f)
    }
    fun nearest(position:Vector3):Pair<Double,Double> {
        var best=Double.POSITIVE_INFINITY
        var along=0.0
        for(i in 1..points.lastIndex) {
            val start=points[i-1].position
            val segment=points[i].position-start
            val squared=segment.dot(segment)
            val t=if(squared>1e-10) ((position-start).dot(segment)/squared).coerceIn(0.0,1.0) else 0.0
            val error=(position-(start+segment*t)).length()
            if(error<best) { best=error; along=cumulative[i-1]+sqrt(squared)*t }
        }
        return along to best
    }
    companion object {
        fun bezier(a:Pose6,b:Vector3,c:Vector3,d:Pose6,samples:Int=128):CinematicPath {
            require(samples>=2)
            return CinematicPath((0..samples).map { i ->
                val t=i.toDouble()/samples
                val u=1-t
                a.copy(position=a.position*(u*u*u)+b*(3*u*u*t)+c*(3*u*t*t)+d.position*(t*t*t),
                    rotation=a.rotation.interpolate(d.rotation,t))
            })
        }
    }
}
