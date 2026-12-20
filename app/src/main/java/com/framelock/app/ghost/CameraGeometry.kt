package com.framelock.app.ghost

import com.framelock.app.ar.gl.*
import com.framelock.core.model.LegalSide
import kotlin.math.*

internal const val NOMINAL_FACE_HEIGHT_M=.22
internal data class GhostIntrinsics(val fx:Double,val fy:Double,val cx:Double,val cy:Double)
internal fun displayIntrinsics(source:com.framelock.app.vision.AnalysisIntrinsics,previewRatio:Double,
                               rotation:Int,width:Int,height:Int):GhostIntrinsics? {
    if(width<=0 || height<=0 || source.width<=0 || source.height<=0 ||
        abs(source.width.toDouble()/source.height/previewRatio-1)>.025) return null
    val sx=source.cx/source.width; val sy=source.cy/source.height
    val fx=source.fx/source.width; val fy=source.fy/source.height
    return when(rotation) {
        0 -> GhostIntrinsics(fx*width,fy*height,sx*width,sy*height)
        90 -> GhostIntrinsics(fy*width,fx*height,(1-sy)*width,sx*height)
        180 -> GhostIntrinsics(fx*width,fy*height,(1-sx)*width,(1-sy)*height)
        270 -> GhostIntrinsics(fy*width,fx*height,sy*width,(1-sx)*height)
        else -> null
    }.takeIf { it!=null && it.fx>0 && it.fy>0 }
}

internal fun warpLandmarks(points:List<GhostPoint>,matrix:FloatArray?,height:Float):List<GhostPoint> {
    if(matrix==null || matrix.size!=9 || height<=0) return points
    return points.mapNotNull { p ->
        val x=p.x*height; val y=p.y*height
        val z=matrix[6]*x+matrix[7]*y+matrix[8]
        if(abs(z)<1e-6) null else GhostPoint((matrix[0]*x+matrix[1]*y+matrix[2])/z/height,
            (matrix[3]*x+matrix[4]*y+matrix[5])/z/height)
    }
}
internal fun estimatedDistance(focalPx:Double,faceHeightPixels:Double):Double? =
    if(focalPx.isFinite() && focalPx>0 && faceHeightPixels.isFinite() && faceHeightPixels>0)
        focalPx*NOMINAL_FACE_HEIGHT_M/faceHeightPixels else null

internal fun mirroredSlots(slots:List<GhostSlot>,side:LegalSide?):List<GhostSlot> =
    if(side==LegalSide.LEFT && slots.size==2) slots.map { it.copy(cx=1-it.cx,yawDeg=-it.yawDeg) } else slots

/** Rotation in camera-local +X right, +Y up, -Z optical coordinates. */
internal fun rotationHomography(k:GhostIntrinsics,reference:Quaternion,current:Quaternion):FloatArray {
    val relative=current.inverse()*reference
    val x=relative.rotate(Vector3(1.0,0.0,0.0))
    val y=relative.rotate(Vector3(0.0,-1.0,0.0))
    val z=relative.rotate(Vector3(0.0,0.0,-1.0))
    val r=arrayOf(doubleArrayOf(x.x,y.x,z.x),doubleArrayOf(-x.y,-y.y,-z.y),doubleArrayOf(-x.z,-y.z,-z.z))
    val a=arrayOf(doubleArrayOf(k.fx,0.0,k.cx),doubleArrayOf(0.0,k.fy,k.cy),doubleArrayOf(0.0,0.0,1.0))
    val b=arrayOf(doubleArrayOf(1/k.fx,0.0,-k.cx/k.fx),doubleArrayOf(0.0,1/k.fy,-k.cy/k.fy),doubleArrayOf(0.0,0.0,1.0))
    fun times(u:Array<DoubleArray>,v:Array<DoubleArray>)=Array(3) { i -> DoubleArray(3) { j -> (0..2).sumOf { u[i][it]*v[it][j] } } }
    return times(times(a,r),b).flatMap { row -> row.map(Double::toFloat) }.toFloatArray()
}

internal class GyroHistory {
    private val samples=ArrayDeque<Pair<Long,Quaternion>>()
    private var last=0L
    private var orientation=Quaternion.IDENTITY
    var version=0L
        private set
    fun reset() { samples.clear(); last=0; orientation=Quaternion.IDENTITY; version++ }
    fun add(timestamp:Long,x:Double,y:Double,z:Double) {
        if(last>0) {
            val dt=(timestamp-last)/1e9
            if(dt !in 0.0.. .10) reset()
            else {
                val axis=Vector3(x,y,z)
                orientation=(orientation*Quaternion.axis(axis,axis.length()*dt)).normalized()
            }
        }
        last=timestamp
        samples.add(timestamp to orientation)
        while(samples.size>120) samples.removeFirst()
    }
    fun at(timestamp:Long):Quaternion? {
        val before=samples.lastOrNull { it.first<=timestamp } ?: return null
        val after=samples.firstOrNull { it.first>=timestamp } ?: return before.second.takeIf { timestamp-before.first<=30_000_000 }
        if(timestamp-before.first>50_000_000 || after.first-timestamp>50_000_000) return null
        return if(after.first==before.first) before.second else before.second.interpolate(after.second,
            (timestamp-before.first).toDouble()/(after.first-before.first))
    }
}

internal fun displayGyro(x:Double,y:Double,z:Double,rotation:Int):Vector3 = when(rotation) {
    1 -> Vector3(y,-x,z)
    2 -> Vector3(-x,-y,z)
    3 -> Vector3(-y,x,z)
    else -> Vector3(x,y,z)
}

internal data class GhostWorldFrame(val pose:Pose6,val projection:FloatArray,val centerDepthM:Double?=null)
internal fun worldDistanceHint(frame:GhostWorldFrame,slot:GhostSlot):String? {
    if(frame.projection.size!=16 || frame.projection[5]<=0) return null
    val estimate=frame.projection[5]*.5*NOMINAL_FACE_HEIGHT_M/slot.faceHeight
    val depth=frame.centerDepthM?.takeIf { abs(slot.cx-.5f)<.08 && abs(slot.cy-.5f)<.15 }
    return "Suggested distance ${String.format(java.util.Locale.US,"%.1f",estimate)} m" +
        if(depth!=null) " · centre depth ${String.format(java.util.Locale.US,"%.1f",depth)} m" else ""
}
internal data class WorldBillboard(val epoch:String,val corners:List<Vector3>)

internal fun worldBillboard(frame:GhostWorldFrame,slot:GhostSlot,bitmapWidth:Int,bitmapHeight:Int,
                            anchorX:Float,anchorY:Float,faceHeight:Float):WorldBillboard? {
    val p=frame.projection
    if(!frame.pose.tracked || p.size!=16 || p[0]<=0 || p[5]<=0 || faceHeight<=0 || slot.faceHeight<=0) return null
    val depth=p[5]*.5*NOMINAL_FACE_HEIGHT_M/slot.faceHeight
    val center=Vector3((2*slot.cx-1+p[8])*depth/p[0],(1-2*slot.cy+p[9])*depth/p[5],-depth)
    val scale=NOMINAL_FACE_HEIGHT_M/faceHeight
    val corners=listOf(0f to 0f,1f to 0f,1f to 1f,0f to 1f).map { (x,y) ->
        frame.pose.world(center+Vector3((x-anchorX)*bitmapWidth*scale,-(y-anchorY)*bitmapHeight*scale,0.0))
    }
    return WorldBillboard(frame.pose.frame,corners)
}

internal fun projectBillboard(billboard:WorldBillboard,frame:GhostWorldFrame,width:Int,height:Int):FloatArray? {
    if(!frame.pose.tracked || billboard.epoch!=frame.pose.frame || width<=0 || height<=0) return null
    val p=frame.projection
    if(p.size!=16) return null
    return billboard.corners.flatMap { world ->
        val local=frame.pose.local(world)
        if(local.z>=-.1) return null
        val x=(p[0]*local.x+p[8]*local.z)/-local.z
        val y=(p[5]*local.y+p[9]*local.z)/-local.z
        listOf(((x+1)*width/2).toFloat(),((1-y)*height/2).toFloat())
    }.toFloatArray()
}
