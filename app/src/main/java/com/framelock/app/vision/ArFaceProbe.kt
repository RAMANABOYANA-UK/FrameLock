package com.framelock.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

internal data class FaceCheck(val epoch:String,val timestampNs:Long,val center:Mark?)

internal fun imageToView(mark:Mark,rotation:Int,transform:FloatArray):Mark? {
    if(transform.size!=6) return null
    val raw=when((rotation+360)%360) {
        90 -> Mark(mark.y,1-mark.x)
        180 -> Mark(1-mark.x,1-mark.y)
        270 -> Mark(1-mark.y,mark.x)
        0 -> mark
        else -> return null
    }
    return Mark(transform[0]+raw.x*(transform[2]-transform[0])+raw.y*(transform[4]-transform[0]),
        transform[1]+raw.x*(transform[3]-transform[1])+raw.y*(transform[5]-transform[1]))
        .takeIf { it.x in 0f..1f && it.y in 0f..1f }
}

/** Runs only on the existing latest-frame worker, after the normal appearance analysis. */
internal class ArFaceProbe(context:Context) {
    private val analyzer=MediaPipeEyelineAnalyzer(context.applicationContext)
    private val app=context.applicationContext
    private var model:FaceLandmarker?=null
    private var failed=false
    private var closed=false
    private var last=0L
    @Volatile var enabled=false
    @Volatile var latest:FaceCheck?=null
        private set
    @Synchronized fun offer(frame:CameraAnalysisFrame) {
        if(closed || !enabled || failed || frame.timestampNs-last<1_000_000_000L ||
            com.framelock.app.capture.DeviceCapabilityEngine.thermal(app)>=2) return
        val image=frame.image ?: return
        val rotation=frame.rotationDegrees ?: return
        val transform=frame.imageToView ?: return
        last=frame.timestampNs
        latest=FaceCheck(frame.epoch,frame.timestampNs,null)
        val pixels=IntArray(image.pixels.size) { i ->
            val y=image.pixels[i].toInt() and 255
            (0xff shl 24) or (y shl 16) or (y shl 8) or y
        }
        val raw=Bitmap.createBitmap(pixels,image.width,image.height,Bitmap.Config.ARGB_8888)
        val bitmap=Bitmap.createBitmap(raw,0,0,raw.width,raw.height,Matrix().apply { postRotate(rotation.toFloat()) },true)
        try {
            val active=model ?: analyzer.createLandmarker().also { model=it }
            val observation=analyzer.observe(active,frame.timestampNs/1_000_000,bitmap)
            val x=observation.faceCenterX
            val y=observation.faceCenterY
            val mark=if(observation.faceDetected && x!=null && y!=null)
                imageToView(Mark(x.toFloat(),y.toFloat()),rotation,transform) else null
            latest=FaceCheck(frame.epoch,frame.timestampNs,mark)
        } catch(_:Exception) { failed=true }
        finally { if(bitmap!==raw) bitmap.recycle(); raw.recycle() }
    }
    @Synchronized fun close() { closed=true; model?.close(); model=null; latest=null }
}
