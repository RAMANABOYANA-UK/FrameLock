package com.framelock.app.ghost

import com.framelock.app.ar.gl.Vector3
import com.google.ar.core.Anchor
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState

/** Render-thread owner of real ARCore anchors for the estimated instructional billboards. */
internal class ArGhostAnchors {
    private data class Entry(val target:WorldBillboard,val center:Vector3,val anchor:Anchor)
    private val entries=mutableMapOf<Int,Entry>()
    fun update(session:Session,targets:Map<Int,WorldBillboard>,epoch:String):Map<Int,WorldBillboard> {
        for(index in entries.keys.toList()) {
            val value=entries.getValue(index)
            if(targets[index]!=value.target || value.target.epoch!=epoch) {
                value.anchor.detach(); entries.remove(index)
            }
        }
        for((index,target) in targets) {
            if(index in entries || target.epoch!=epoch) continue
            val center=target.corners.reduce(Vector3::plus)*.25
            val anchor=runCatching { session.createAnchor(Pose.makeTranslation(center.x.toFloat(),center.y.toFloat(),center.z.toFloat())) }.getOrNull() ?: continue
            entries[index]=Entry(target,center,anchor)
        }
        return entries.mapNotNull { (index,value) ->
            if(value.anchor.trackingState!=TrackingState.TRACKING) return@mapNotNull null
            val p=value.anchor.pose
            val shift=Vector3(p.tx().toDouble(),p.ty().toDouble(),p.tz().toDouble())-value.center
            index to value.target.copy(corners=value.target.corners.map { it+shift })
        }.toMap()
    }
    fun clear() { entries.values.forEach { it.anchor.detach() }; entries.clear() }
}
