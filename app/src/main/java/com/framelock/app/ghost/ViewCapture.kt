package com.framelock.app.ghost

import android.graphics.Bitmap

internal data class ViewCapture(val yaw:Float,val pitch:Float,val image:Bitmap,val anchorX:Float,val anchorY:Float,
    val faceHeightPx:Float,val landmarks:List<GhostPoint>,val alpha:FloatArray,val mirrored:Boolean=false, val meshLandmarks:List<MeshPoint> = emptyList(),val faceMatrix:FloatArray?=null)
