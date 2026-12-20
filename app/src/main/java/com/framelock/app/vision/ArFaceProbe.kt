package com.framelock.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker

internal data class FaceCheck(val epoch:String,val timestampNs:Long,val center:Mark?,val geometry:SubjectGeometry?=null,
    val body:BodyGeometry?=null,val cameraId:String?=null,val processedNs:Long=0)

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

/** Camera2 preview and analysis must cover the same aspect before using normalized coordinates. */
internal fun camera2SubjectTransform(sourceRatio:Float,previewRatio:Float,rotation:Int,mirrored:Boolean):FloatArray? {
    if(sourceRatio<=0f || previewRatio<=0f || kotlin.math.abs(sourceRatio/previewRatio-1f)>.025f) return null
    if((rotation+360)%360 !in listOf(0,90,180,270)) return null
    return listOf(Mark(0f,0f),Mark(1f,0f),Mark(0f,1f)).flatMap {
        val mark=previewMark(it.x,it.y,sourceRatio,previewRatio,rotation,mirrored)
        listOf(mark.x,mark.y)
    }.toFloatArray()
}

/** Runs only on the existing latest-frame worker, after the normal appearance analysis. */
internal class ArFaceProbe(context:Context) {
    private val analyzer=MediaPipeEyelineAnalyzer(context.applicationContext)
    private val app=context.applicationContext
    private var model:FaceLandmarker?=null
    private var bodyModel:BodyLandmarker?=null
    private var bodyFailed=false
    private var failed=false
    private var closed=false
    private var last=0L
    @Volatile var enabled=false
    @Volatile var bodyEnabled=false
    @Volatile var latest:FaceCheck?=null
        private set
    @Volatile private var generation=0L
    fun invalidateEvidence() { generation++; latest=null }
    @Synchronized fun offer(frame:CameraAnalysisFrame) {
        if(closed || !NativeVision.supported || !enabled || (failed && (!bodyEnabled || bodyFailed)) || frame.timestampNs-last<1_000_000_000L ||
            com.framelock.app.capture.DeviceCapabilityEngine.thermal(app)>=2) return
        val image=frame.image ?: return
        val rotation=frame.rotationDegrees ?: return
        val transform=frame.imageToView ?: if(frame.epoch.isEmpty()) {
            val camera=frame.camera ?: return
            val width=camera.previewWidth ?: return
            val height=camera.previewHeight ?: return
            camera2SubjectTransform(image.width.toFloat()/image.height,width.toFloat()/height,rotation,frame.mirrored)
        } else null
        if(transform==null) return
        last=frame.timestampNs
        val startedGeneration=generation
        val startedNs=System.nanoTime()
        latest=FaceCheck(frame.epoch,frame.timestampNs,null,cameraId=frame.camera?.cameraId)
        val pixels=IntArray(image.pixels.size) { i ->
            val y=image.pixels[i].toInt() and 255
            (0xff shl 24) or (y shl 16) or (y shl 8) or y
        }
        val raw=Bitmap.createBitmap(pixels,image.width,image.height,Bitmap.Config.ARGB_8888)
        val bitmap=Bitmap.createBitmap(raw,0,0,raw.width,raw.height,Matrix().apply { postRotate(rotation.toFloat()) },true)
        try {
            val geometry=if(failed) null else try {
                val active=model ?: analyzer.createLandmarker().also { model=it }
                val face=analyzer.detect(active,bitmap).faceLandmarks().singleOrNull()
                face?.let { subjectGeometry(it.map { point -> Mark(point.x(),point.y()) },rotation,transform) }
            } catch(_:Exception) { failed=true; null }
            val body=if(!bodyEnabled || bodyFailed) null else try {
                val active=bodyModel ?: BodyLandmarker(app).also { bodyModel=it }
                active.observe(bitmap,rotation,transform)
            } catch(_:Exception) { bodyFailed=true; null }
            if(generation==startedGeneration && enabled)
                latest=FaceCheck(frame.epoch,frame.timestampNs,geometry?.bounds?.center,geometry,body,
                    frame.camera?.cameraId,startedNs)
        }
        finally { if(bitmap!==raw) bitmap.recycle(); raw.recycle() }
    }
    @Synchronized fun close() { closed=true; model?.close(); bodyModel?.close(); model=null; bodyModel=null; latest=null }
}
