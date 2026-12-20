package com.framelock.app.ghost

import kotlin.math.abs
import kotlin.math.hypot

internal data class FaceBox(val left:Float,val top:Float,val right:Float,val bottom:Float,val yaw:Float?,
    val pose:HeadPose?=null,val landmarks:List<GhostPoint> = emptyList(),val clothing:List<Float> = emptyList(),
    val blink:Float?=null,val jaw:Float?=null,val meshLandmarks:List<MeshPoint> = emptyList(),val faceMatrix:FloatArray?=null) {
    val width get()=right-left
    val height get()=bottom-top
    val face get()=LiveFace((left+right)/2,(top+bottom)/2,height,yaw)
    fun contains(x:Float,y:Float)=x in left..right && y in top..bottom
}

internal data class CropBox(val left:Float,val top:Float,val right:Float,val bottom:Float) {
    fun contains(x:Float,y:Float)=x in left..right && y in top..bottom
    val width get()=right-left
    val height get()=bottom-top
}

internal fun tapFace(faces:List<FaceBox>,x:Float,y:Float):Int? =
    faces.indices.filter { faces[it].contains(x,y) }.singleOrNull()

internal fun faceCrop(face:FaceBox,aspect:Float,wholeBody:Boolean,body:CropBox?=null):CropBox? {
    if(aspect<=0 || face.height<.035f || face.width<=0 || face.left<0 || face.top<0 || face.right>1 || face.bottom>1) return null
    if(wholeBody) return body?.takeIf { it.height>.15f && it.width>.05f && it.contains(face.face.cx,face.face.cy) }
    val horizontal=maxOf(face.width*1.4f,face.height*1.15f/aspect)
    return CropBox((face.face.cx-horizontal/2).coerceAtLeast(0f),(face.top-face.height*.35f).coerceAtLeast(0f),
        (face.face.cx+horizontal/2).coerceAtMost(1f),(face.bottom+face.height*1.2f).coerceAtMost(1f))
}

/** Conservative spatial correspondence for the first stage, with no identity features. */
internal fun assignFaces(previous:List<LiveFace?>,faces:List<FaceBox>,aspect:Float):List<Int?> {
    if(previous.isEmpty()) return emptyList()
    val options=previous.map { prior ->
        if(prior==null) emptyList() else faces.indices.mapNotNull { index ->
            val current=faces[index].face
            val cost=hypot((current.cx-prior.cx)*aspect,current.cy-prior.cy)+
                abs(current.faceHeight-prior.faceHeight)
            (index to cost).takeIf { cost<.22f }
        }.sortedBy { it.second }
    }
    val assignments=options.map { candidates ->
        if(candidates.size>1 && candidates[1].second-candidates[0].second<.035f) null else candidates.firstOrNull()?.first
    }
    return assignments.map { index -> index?.takeIf { assignments.count { other -> other==index }==1 } }
}

internal data class GhostPlacement(val left:Float,val top:Float,val right:Float,val bottom:Float)

/** Position the transparent bitmap by its original face anchor, maintaining its original aspect. */
internal fun ghostPlacement(slot:GhostSlot,viewWidth:Float,viewHeight:Float,bitmapWidth:Int,bitmapHeight:Int,
                            anchorX:Float,anchorY:Float,faceHeightPx:Float):GhostPlacement? {
    if(viewWidth<=0 || viewHeight<=0 || bitmapWidth<=0 || bitmapHeight<=0 || faceHeightPx<=0 ||
        !faceHeightPx.isFinite()) return null
    val scale=slot.faceHeight*viewHeight/faceHeightPx
    val left=slot.cx*viewWidth-anchorX*bitmapWidth*scale
    val top=slot.cy*viewHeight-anchorY*bitmapHeight*scale
    return GhostPlacement(left,top,left+bitmapWidth*scale,top+bitmapHeight*scale)
}

internal fun ghostIntervalMs(thermal:Int):Long? = when { thermal>=4 -> null; thermal>=2 -> 400L; else -> 200L }

internal fun canMatch(face:LiveFace?,slot:GhostSlot,aspect:Float,previous:Boolean):Boolean =
    face!=null && !slot.rearView && face.yawDeg!=null && face.yawDeg.isFinite() &&
        face.cx.isFinite() && face.cy.isFinite() && face.faceHeight.isFinite() && face.faceHeight>0 &&
        isMatch(slotError(face,slot,aspect),previous)
