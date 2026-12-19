package com.framelock.app.memory

import android.graphics.Bitmap
import com.framelock.core.continuity.GrayFrame
import com.framelock.core.model.FrameContext
import com.framelock.core.model.FrameIntrinsics
import com.framelock.core.model.SpatialCamera
import com.framelock.core.model.TrackingState
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.TrackingState as ArTracking

internal data class ReferenceInput(
    val bitmap: Bitmap,
    val timestampNs: Long? = null,
    val spatial: SpatialCamera? = null,
    val intrinsics: FrameIntrinsics? = null,
    val cameraId: String? = null,
    val context: FrameContext? = null,
    val kind: String = "preview"
)

internal fun Bitmap.gray(): GrayFrame {
    val pixels = IntArray(width * height)
    getPixels(pixels,0,width,0,0,width,height)
    for(i in pixels.indices) {
        val color=pixels[i]
        pixels[i]=((color shr 16 and 255)*77+(color shr 8 and 255)*150+(color and 255)*29) shr 8
    }
    return GrayFrame(width,height,pixels)
}

// Copy the three planes while the AR image is valid. Conversion and feature extraction run on the worker.
internal fun Frame.copyReference(sessionId: String, cameraId: String?, viewWidth: Int, viewHeight: Int,
                                 context: FrameContext?,maxDimension:Int=320): (() -> ReferenceInput)? {
    if(timestamp == 0L || viewWidth <= 0 || viewHeight <= 0) return null
    val corners = FloatArray(6)
    transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, floatArrayOf(0f,0f,1f,0f,0f,1f),
        Coordinates2d.IMAGE_PIXELS,corners)
    val pose = camera.displayOrientedPose
    val spatial = SpatialCamera(sessionId,pose.translation.map { it.toDouble() },
        pose.rotationQuaternion.map { it.toDouble() },
        if(camera.trackingState == ArTracking.TRACKING) TrackingState.TRACKING else TrackingState.PAUSED)
    val intr = camera.imageIntrinsics
    val metadata = FrameIntrinsics(intr.focalLength[0],intr.focalLength[1],intr.principalPoint[0],
        intr.principalPoint[1],intr.imageDimensions[0],intr.imageDimensions[1])
    return acquireCameraImage().use { image ->
        if(image.timestamp != timestamp) return null
        data class Plane(val data: ByteArray,val row: Int,val stride: Int)
        val planes = image.planes.map { plane ->
            val buffer=plane.buffer
            Plane(ByteArray(buffer.remaining()).also { buffer.get(it) },plane.rowStride,plane.pixelStride)
        }
        val sourceWidth=image.width
        val sourceHeight=image.height
        val stamp=image.timestamp
        val scale=maxDimension.toDouble()/maxOf(viewWidth,viewHeight)
        val width=(viewWidth*scale).toInt().coerceAtLeast(1)
        val height=(viewHeight*scale).toInt().coerceAtLeast(1)
        val convert: () -> ReferenceInput = {
            val pixels=IntArray(width*height)
            fun value(plane: Plane,x: Int,y: Int) =
                plane.data[(y*plane.row+x*plane.stride).coerceIn(0,plane.data.lastIndex)].toInt() and 255
            for(y in 0 until height) for(x in 0 until width) {
                val u=(x+0.5f)/width
                val v=(y+0.5f)/height
                val ix=(corners[0]+u*(corners[2]-corners[0])+v*(corners[4]-corners[0])).toInt().coerceIn(0,sourceWidth-1)
                val iy=(corners[1]+u*(corners[3]-corners[1])+v*(corners[5]-corners[1])).toInt().coerceIn(0,sourceHeight-1)
                val l=value(planes[0],ix,iy)
                val cb=value(planes[1],ix/2,iy/2)-128
                val cr=value(planes[2],ix/2,iy/2)-128
                val red=(l+1.402*cr).toInt().coerceIn(0,255)
                val green=(l-0.344136*cb-0.714136*cr).toInt().coerceIn(0,255)
                val blue=(l+1.772*cb).toInt().coerceIn(0,255)
                pixels[y*width+x]=0xff000000.toInt() or (red shl 16) or (green shl 8) or blue
            }
            ReferenceInput(Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888),stamp,
                spatial,metadata,cameraId,context=context,kind="AR analysis image")
        }
        convert
    }
}
