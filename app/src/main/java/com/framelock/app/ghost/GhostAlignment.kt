package com.framelock.app.ghost

import kotlin.math.*

internal data class GhostPoint(val x:Float,val y:Float)
internal data class HeadPose(val yaw:Float,val pitch:Float,val roll:Float)
internal data class Similarity(val scale:Float,val angle:Float,val dx:Float,val dy:Float,val residual:Float,
    val translationX:Float=dx,val translationY:Float=dy)

internal fun headPose(matrix:FloatArray):HeadPose? {
    if(matrix.size<16 || matrix.any { !it.isFinite() }) return null
    val yaw=com.framelock.app.vision.extractHeadYaw(matrix) ?: return null
    val pitch=atan2(-matrix[9],hypot(matrix[8],matrix[10]))
    val roll=atan2(matrix[1],matrix[5])
    fun degrees(x:Float)=Math.toDegrees(x.toDouble()).toFloat()
    return HeadPose(yaw.toFloat(),degrees(pitch),degrees(roll))
}

/** Closed-form least-squares similarity, in aspect-corrected normalized image coordinates. */
internal fun similarity(from:List<GhostPoint>,to:List<GhostPoint>):Similarity? {
    if(from.size!=to.size || from.size<3 || (from+to).any { !it.x.isFinite() || !it.y.isFinite() }) return null
    fun center(p:List<GhostPoint>)=GhostPoint(p.map { it.x }.average().toFloat(),p.map { it.y }.average().toFloat())
    val a=center(from); val b=center(to)
    var dot=0.0; var cross=0.0; var variance=0.0
    for(i in from.indices) {
        val x=from[i].x-a.x; val y=from[i].y-a.y
        val u=to[i].x-b.x; val v=to[i].y-b.y
        dot+=x*u+y*v; cross+=x*v-y*u; variance+=x*x+y*y
    }
    if(variance<1e-9) return null
    val scale=hypot(dot,cross)/variance
    if(scale<1e-6 || !scale.isFinite()) return null
    val theta=atan2(cross,dot); val c=cos(theta)*scale; val s=sin(theta)*scale
    val error=from.indices.sumOf { i ->
        val x=from[i].x-a.x; val y=from[i].y-a.y
        (c*x-s*y+b.x-to[i].x).pow(2)+(s*x+c*y+b.y-to[i].y).pow(2)
    }
    return Similarity(scale.toFloat(),theta.toFloat(),b.x-a.x,b.y-a.y,sqrt(error/from.size).toFloat(),
        (b.x-c*a.x+s*a.y).toFloat(),(b.y-s*a.x-c*a.y).toFloat())
}

internal fun targetLandmarks(points:List<GhostPoint>,face:LiveFace,slot:GhostSlot,aspect:Float):List<GhostPoint> =
    points.map { GhostPoint((slot.cx+(it.x-face.cx)*slot.faceHeight/face.faceHeight)*aspect,
        slot.cy+(it.y-face.cy)*slot.faceHeight/face.faceHeight) }

internal fun alignmentError(live:FaceBox,slot:GhostSlot,reference:List<GhostPoint>,aspect:Float):Float? {
    if(slot.rearView || live.pose==null) return null
    val transform=similarity(live.landmarks.map { GhostPoint(it.x*aspect,it.y) },reference)
    val pose=live.pose
    val rotation=(abs(pose.yaw-slot.yawDeg)+abs(pose.pitch)+abs(pose.roll))/180f
    return if(transform!=null) hypot(transform.dx,transform.dy)*3f+abs(ln(transform.scale))*.5f+
        abs(transform.angle)*.2f+transform.residual*3f+rotation*.3f
    else slotError(live.face,slot,aspect)+rotation*.2f
}

internal fun medianError(values:List<Float>):Float? = values.takeIf { it.size>=5 }?.sorted()?.let { it[it.size/2] }

/** Image-space body proportions and shoulder tilt, only from visible full-body landmarks. */
internal data class BodySignature(val lengths:List<Float>,val shoulderAngle:Float)
internal fun bodySignature(body:com.framelock.app.vision.BodyGeometry?,aspect:Float):BodySignature? {
    val bounds=body?.fullBounds ?: return null
    val shoulders=body.shoulders ?: return null
    if(bounds.height<=0 || body.segments.size<12) return null
    val lengths=body.segments.map { (a,b) -> hypot((a.x-b.x)*aspect,a.y-b.y)/bounds.height }.sorted()
    return BodySignature(lengths,atan2(shoulders.second.y-shoulders.first.y,(shoulders.second.x-shoulders.first.x)*aspect))
}
internal fun bodyMatches(reference:BodySignature?,observed:BodySignature?):Boolean? {
    if(reference==null || observed==null || reference.lengths.size!=observed.lengths.size) return null
    val delta=reference.lengths.zip(observed.lengths).map { abs(it.first-it.second) }.average()
    val angle=abs(atan2(sin(reference.shoulderAngle-observed.shoulderAngle),cos(reference.shoulderAngle-observed.shoulderAngle)))
    return delta<=.07 && angle<=.25
}

internal fun geometryInstruction(transform:Similarity?,face:LiveFace,slot:GhostSlot,aspect:Float):String {
    if(transform==null) return instruction(face,slot,aspect)
    return when {
        transform.scale>1.18f -> "Step closer"
        transform.scale<.85f -> "Step back"
        abs(transform.dx)>.03f && abs(transform.dx)>=abs(transform.dy) -> if(transform.dx>0) "Move right" else "Move left"
        abs(transform.dy)>.03f -> if(transform.dy>0) "Move down" else "Move up"
        abs(transform.angle)>.15f -> "Tilt your head slightly"
        else -> instruction(face,slot,aspect)
    }
}
