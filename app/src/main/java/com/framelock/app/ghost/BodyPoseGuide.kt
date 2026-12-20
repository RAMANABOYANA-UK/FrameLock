package com.framelock.app.ghost

import com.framelock.app.vision.BodyGeometry
import com.framelock.app.vision.Mark
import com.framelock.app.vision.SubjectRegion
import com.framelock.app.vision.bodyLinks
import kotlin.math.*

internal val poseLinks=listOf(7 to 0,8 to 0,0 to 11,0 to 12,11 to 12,
    11 to 13,13 to 15,12 to 14,14 to 16,11 to 23,12 to 24,23 to 24,
    23 to 25,25 to 27,27 to 29,29 to 31,24 to 26,26 to 28,28 to 30,30 to 32)

private data class Limb(val start:Int,val end:Int,val part:String)
private val limbs=listOf(Limb(11,13,"arm"),Limb(12,14,"arm"),Limb(13,15,"forearm"),Limb(14,16,"forearm"),
    Limb(23,25,"thigh"),Limb(24,26,"thigh"),Limb(25,27,"lower leg"),Limb(26,28,"lower leg"))

/** Isotropic image coordinates relative to the head, in units of the measured body height. */
internal data class BodyPoseTarget(val label:String,val points:List<GhostPoint?>,val signature:BodySignature)
internal data class PoseEvaluation(val meanErrorDeg:Float?,val maxErrorDeg:Float?,val matches:Boolean?,val instruction:String)

private fun metricPose(body:BodyGeometry?,aspect:Float,head:Mark?=null):List<GhostPoint?>? {
    if(body==null || !aspect.isFinite() || aspect<=0 || body.visiblePoints.size!=33) return null
    val height=body.fullBounds?.height?.takeIf { it>0 } ?: return null
    val anchor=head ?: body.visiblePoints[0] ?: return null
    return body.visiblePoints.map { p -> p?.let { GhostPoint((it.x-anchor.x)*aspect/height,(it.y-anchor.y)/height) } }
}

/** Preserve the measured torso and legs; construct relaxed arms from the captured limb lengths. */
internal fun bodyTarget(body:BodyGeometry?,aspect:Float,head:Mark?=null,relaxed:Boolean=false,label:String="Reference pose"):BodyPoseTarget? {
    val points=metricPose(body,aspect,head)?.toMutableList() ?: return null
    val signature=bodySignature(body,aspect) ?: return null
    if(limbs.any { points[it.start]==null || points[it.end]==null }) return null
    // A zero-length segment cannot establish an angle or a meaningful preset.
    if(limbs.any { limb -> val a=points[limb.start]!!; val b=points[limb.end]!!; hypot(b.x-a.x,b.y-a.y)<.005f }) return null
    if(relaxed) for((shoulder,elbow,wrist) in listOf(Triple(11,13,15),Triple(12,14,16))) {
        val a=points[shoulder]!!; val b=points[elbow]!!; val c=points[wrist]!!
        val upper=hypot(b.x-a.x,b.y-a.y); val lower=hypot(c.x-b.x,c.y-b.y)
        val side=if(a.x<points[if(shoulder==11) 12 else 11]!!.x) -1f else 1f
        val direction=GhostPoint(side*.12f,sqrt(1f-.12f*.12f))
        points[elbow]=GhostPoint(a.x+upper*direction.x,a.y+upper*direction.y)
        points[wrist]=points[elbow]!!.let { GhostPoint(it.x+lower*direction.x,it.y+lower*direction.y) }
        // Finger landmarks belong to the photo, so omit them from the synthetic arm pose.
        for(i in if(shoulder==11) listOf(17,19,21) else listOf(18,20,22)) points[i]=null
    }
    return BodyPoseTarget(label,points,if(relaxed) metricSignature(points) ?: return null else signature)
}

internal fun poseSegments(target:BodyPoseTarget,slot:GhostSlot,heightInFaces:Float,width:Float,height:Float):List<Pair<GhostPoint,GhostPoint>> {
    if(width<=0 || height<=0 || !heightInFaces.isFinite() || heightInFaces<=0) return emptyList()
    val scale=slot.faceHeight*height*heightInFaces
    fun point(i:Int)=target.points.getOrNull(i)?.let { GhostPoint(slot.cx*width+it.x*scale,slot.cy*height+it.y*scale) }
    return poseLinks.mapNotNull { (a,b) -> point(a)?.let { start -> point(b)?.let { start to it } } }
}

private fun metricSignature(points:List<GhostPoint?>):BodySignature? {
    val visible=points.filterNotNull()
    if(visible.isEmpty()) return null
    fun pair(a:Int,b:Int)=points[a]?.let { start -> points[b]?.let { end -> Mark(start.x,start.y) to Mark(end.x,end.y) } }
    val bounds=SubjectRegion(visible.minOf { it.x },visible.minOf { it.y },visible.maxOf { it.x },visible.maxOf { it.y })
    return bodySignature(BodyGeometry(bodyLinks.mapNotNull { (a,b) -> pair(a,b) },pair(11,12),bounds),1f)
}

/** Compare against the same gyro-warped target that is drawn on the preview. */
internal fun warpBodyTarget(target:BodyPoseTarget?,slot:GhostSlot,heightInFaces:Float,aspect:Float,viewHeight:Float,matrix:FloatArray?):BodyPoseTarget? {
    if(target==null || matrix==null) return target
    if(matrix.size!=9 || viewHeight<=0 || aspect<=0 || heightInFaces<=0) return null
    val scale=slot.faceHeight*heightInFaces
    val points=target.points.map { p ->
        p?.let { warpLandmarks(listOf(GhostPoint(slot.cx*aspect+p.x*scale,slot.cy+p.y*scale)),matrix,viewHeight).singleOrNull() }
    }
    if(points.filterNotNull().any { !it.x.isFinite() || !it.y.isFinite() }) return null
    return target.copy(points=points,signature=metricSignature(points) ?: return null)
}
internal fun evaluateBodyPose(target:BodyPoseTarget?,observed:BodyGeometry?,aspect:Float):PoseEvaluation {
    fun unknown()=PoseEvaluation(null,null,null,"Body pose not verified · show the whole body and limbs.")
    if(target==null) return unknown()
    val p=metricPose(observed,aspect) ?: return unknown()
    val signature=bodyMatches(target.signature,bodySignature(observed,aspect)) ?: return unknown()
    data class Error(val limb:Limb,val degrees:Float,val dy:Float,val dx:Float)
    val errors=limbs.map { limb ->
        val ta=target.points.getOrNull(limb.start) ?: return unknown()
        val tb=target.points.getOrNull(limb.end) ?: return unknown()
        val oa=p[limb.start] ?: return unknown()
        val ob=p[limb.end] ?: return unknown()
        val tx=tb.x-ta.x; val ty=tb.y-ta.y
        val ox=ob.x-oa.x; val oy=ob.y-oa.y
        val tl=hypot(tx,ty); val ol=hypot(ox,oy)
        if(tl<.005f || ol<.005f) return unknown()
        val delta=atan2(tx*oy-ty*ox,tx*ox+ty*oy)
        Error(limb,abs(delta)*180f/PI.toFloat(),ty/tl-oy/ol,tx/tl-ox/ol)
    }
    val max=errors.maxOf { it.degrees }
    // Correct the proximal joint first when its error is within five degrees of the worst joint.
    val worst=errors.first { it.degrees>=max-5f }
    val mean=errors.map { it.degrees }.average().toFloat()
    val matches=signature && mean<=15f && max<=25f
    if(matches) return PoseEvaluation(mean,max,true,"Body pose aligned")
    val limb=worst.limb
    val side=if(target.points[if(limb.start%2==1) 11 else 12]!!.x<target.points[if(limb.start%2==1) 12 else 11]!!.x) "screen-left" else "screen-right"
    val adjustment=if(max<=25f) "Match the reference stance and shoulders." else
        if(abs(worst.dy)>=abs(worst.dx)) "${if(worst.dy<0) "Raise" else "Lower"} your $side ${limb.part}."
        else "Move your $side ${limb.part} ${if(worst.dx<0) "left" else "right"}."
    return PoseEvaluation(mean,max,false,adjustment)
}

/** A single pose is usable only when its nose lies in the tracked face box (with a small margin). */
internal fun bodyBelongsToFace(body:BodyGeometry?,face:LiveFace?):Boolean {
    val nose=body?.visiblePoints?.getOrNull(0) ?: return false
    if(face==null || face.faceHeight<=0) return false
    return abs(nose.x-face.cx)<=face.faceHeight*.75f && abs(nose.y-face.cy)<=face.faceHeight*.65f
}

internal fun bodySampleDue(now:Long,last:Long,thermal:Int):Boolean =
    thermal<2 && (last==0L || now-last>=500L)
