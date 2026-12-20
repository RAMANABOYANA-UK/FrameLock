package com.framelock.app.ghost

import kotlin.math.*

internal data class TrackState(val face:LiveFace,val vx:Float=0f,val vy:Float=0f,val vh:Float=0f,
    val time:Long,val clothing:List<Float> = emptyList(),val variance:Float=.02f,
    val raw:LiveFace=face,val derivatives:List<Float> = listOf(0f,0f,0f))

internal data class EuroValue(val value:Float,val derivative:Float)
internal fun oneEuro(previous:Float,previousRaw:Float,previousDerivative:Float,value:Float,dt:Float):EuroValue {
    fun alpha(cutoff:Float)=1f/(1f+1f/(2f*PI.toFloat()*cutoff*dt))
    val derivative=previousDerivative+alpha(1f)*((value-previousRaw)/dt-previousDerivative)
    val gain=alpha(1.2f+5f*abs(derivative))
    return EuroValue(previous+gain*(value-previous),derivative)
}

internal fun predictTrack(state:TrackState,time:Long):LiveFace {
    val dt=((time-state.time)/1000f).coerceIn(0f,1.5f)
    return state.face.copy(cx=state.face.cx+state.vx*dt,cy=state.face.cy+state.vy*dt,
        faceHeight=(state.face.faceHeight+state.vh*dt).coerceAtLeast(.01f))
}

/** Constant velocity prediction with scalar Kalman gain and motion-adaptive smoothing. */
internal fun updateTrack(old:TrackState?,face:LiveFace,time:Long,clothing:List<Float>):TrackState {
    if(old==null || time<=old.time) return TrackState(face,time=time,clothing=clothing)
    val dt=((time-old.time)/1000f).coerceIn(.03f,1.5f)
    val p=predictTrack(old,time)
    val variance=old.variance+.015f*dt
    val gain=(variance/(variance+.006f)).coerceIn(.2f,.95f)
    fun blend(a:Float,b:Float)=a+(b-a)*gain
    val x=oneEuro(old.face.cx,old.raw.cx,old.derivatives[0],blend(p.cx,face.cx),dt)
    val y=oneEuro(old.face.cy,old.raw.cy,old.derivatives[1],blend(p.cy,face.cy),dt)
    val h=oneEuro(old.face.faceHeight,old.raw.faceHeight,old.derivatives[2],blend(p.faceHeight,face.faceHeight),dt)
    return TrackState(face.copy(cx=x.value,cy=y.value,faceHeight=h.value),
        old.vx*.55f+(face.cx-old.face.cx)/dt*.45f,old.vy*.55f+(face.cy-old.face.cy)/dt*.45f,
        old.vh*.55f+(face.faceHeight-old.face.faceHeight)/dt*.45f,time,
        if(old.clothing.isEmpty()) clothing else old.clothing,(1-gain)*variance,face,listOf(x.derivative,y.derivative,h.derivative))
}

internal fun clothingDifference(a:List<Float>,b:List<Float>):Float =
    if(a.isEmpty() || a.size!=b.size) 0f else a.zip(b).sumOf { abs(it.first-it.second).toDouble() }.toFloat()/2

/** Exhaustive assignment for the two slots. Ambiguous global assignments leave both unverified. */
internal fun trackAssignment(tracks:List<TrackState?>,faces:List<FaceBox>,time:Long,aspect:Float):List<Int?> {
    val choices=mutableListOf<Pair<List<Int?>,Float>>()
    fun search(index:Int,used:Set<Int>,result:List<Int?>,cost:Float) {
        if(index==tracks.size) { choices.add(result to cost); return }
        search(index+1,used,result+listOf(null),cost+.32f)
        val track=tracks[index]?.takeIf { time-it.time in 0..1500 } ?: return
        val predicted=predictTrack(track,time)
        faces.forEachIndexed { i,box ->
            if(i in used) return@forEachIndexed
            val face=box.face
            val distance=hypot((face.cx-predicted.cx)*aspect,face.cy-predicted.cy)+abs(face.faceHeight-predicted.faceHeight)
            if(distance<.35f) search(index+1,used+i,result+i,cost+distance+.20f*clothingDifference(track.clothing,box.clothing))
        }
    }
    search(0,emptySet(),emptyList(),0f)
    val ordered=choices.sortedBy { it.second }
    val best=ordered.first()
    val competing=ordered.drop(1).takeWhile { it.second-best.second<.025f }
    return best.first.mapIndexed { i,value -> value?.takeIf { competing.none { it.first[i]!=value } } }
}
