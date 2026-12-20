package com.framelock.app.ghost

import kotlin.math.abs

internal data class ViewChoice(val primary:Int,val secondary:Int?,val weight:Float,val deltaDeg:Float,
    val primaryMirrored:Boolean=false,val secondaryMirrored:Boolean=false,val nearestYaw:Float=0f)

internal fun chooseViews(yaws:List<Float>,target:Float):ViewChoice? {
    if(!target.isFinite()) return null
    data class Candidate(val index:Int,val yaw:Float,val mirror:Boolean)
    val real=yaws.mapIndexedNotNull { i,y -> y.takeIf(Float::isFinite)?.let { Candidate(i,it,false) } }
    if(real.isEmpty()) return null
    val nearestReal=real.minBy { abs(it.yaw-target) }
    val candidates=real+real.filter { abs(it.yaw)>.01f }.map { Candidate(it.index,-it.yaw,true) }
        .filter { abs(it.yaw-target)+8<abs(nearestReal.yaw-target) }
    val nearest=candidates.minWith(compareBy<Candidate> { abs(it.yaw-target) }.thenBy { it.mirror })
    val low=candidates.filter { it.yaw<=target }.maxByOrNull { it.yaw }
    val high=candidates.filter { it.yaw>=target }.minByOrNull { it.yaw }
    if(low==null || high==null || low.yaw==high.yaw) return ViewChoice(nearest.index,null,1f,abs(nearest.yaw-target),nearest.mirror,nearestYaw=nearest.yaw)
    val a=if(nearest==low) low else high
    val b=if(a==low) high else low
    val weight=abs(b.yaw-target)/abs(b.yaw-a.yaw)
    return ViewChoice(a.index,b.index,weight,abs(nearest.yaw-target),a.mirror,b.mirror,nearest.yaw)
}

internal fun mirrorLandmarks(points:List<GhostPoint>):List<GhostPoint> {
    val flipped=points.map { GhostPoint(1-it.x,it.y) }
    return if(flipped.size==5) listOf(flipped[1],flipped[0],flipped[2],flipped[4],flipped[3]) else flipped
}

internal val scanBins=listOf(0,30,-30,60,-60)
internal data class ScanState(val slot:Int,val started:Long,val filled:Set<Int> = emptySet(),val candidate:Int?=null,val count:Int=0) {
    val complete get()=0 in filled && (30 in filled || -30 in filled)
    fun observe(yaw:Float?,good:Boolean,now:Long):ScanState {
        if(now-started>45_000 || !good || yaw==null) return copy(candidate=null,count=0)
        val bin=scanBins.firstOrNull { it !in filled && abs(yaw-it)<=8 } ?: return copy(candidate=null,count=0)
        return copy(candidate=bin,count=if(candidate==bin) count+1 else 1)
    }
    fun capture(bin:Int)=copy(filled=filled+bin,candidate=null,count=0)
    fun finished(now:Long,skip:Boolean=false)=skip || now-started>45_000 || filled.size==scanBins.size
}

internal fun <T> discardedViews(old:List<T>,proposed:List<T>,retained:Set<T>):List<T> =
    (old+proposed).distinct().filter { it !in retained }

internal data class ViewBudgetItem(val slot:Int,val index:Int,val yaw:Float,val bytes:Long)
internal fun evictViews(items:List<ViewBudgetItem>,budget:Long=24L*1024*1024):List<ViewBudgetItem> {
    val keep=items.toMutableList()
    while(keep.sumOf { it.bytes }>budget || keep.groupBy { it.slot }.values.any { it.size>5 }) {
        val over=keep.groupBy { it.slot }.filterValues { it.size>5 }.keys
        val candidates=keep.filter { it.index!=0 && (over.isEmpty() || it.slot in over) }
        val remove=candidates.minByOrNull { item ->
            keep.filter { it.slot==item.slot && it.index!=item.index }.minOfOrNull { abs(it.yaw-item.yaw) } ?: Float.MAX_VALUE
        } ?: break
        keep.remove(remove)
    }
    return keep
}
