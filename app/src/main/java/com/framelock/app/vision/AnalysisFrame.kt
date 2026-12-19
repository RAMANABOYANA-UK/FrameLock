package com.framelock.app.vision

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import java.io.Closeable
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** A small, owned image copy. Camera-owned Image/Plane buffers never cross this boundary. */
data class GrayAnalysisImage(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0 && pixels.size == width * height)
    }
}

/** Reads a strided Y plane into a bounded, tightly packed grayscale image. */
internal fun sampleGrayPlane(
    source: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
    maxDimension: Int = 320
): GrayAnalysisImage {
    require(width > 0 && height > 0 && rowStride > 0 && pixelStride > 0 && maxDimension > 0)
    val scale = minOf(1.0, maxDimension.toDouble() / maxOf(width, height))
    val outWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val outHeight = (height * scale).roundToInt().coerceAtLeast(1)
    val base = source.position()
    val output = ByteArray(outWidth * outHeight)
    for (y in 0 until outHeight) {
        val sourceY = (y * height / outHeight).coerceAtMost(height - 1)
        for (x in 0 until outWidth) {
            val sourceX = ((x + 0.5) * width / outWidth).toInt().coerceAtMost(width - 1)
            val offset = base + sourceY * rowStride + sourceX * pixelStride
            require(offset < source.limit()) { "Y plane stride exceeds its buffer" }
            output[y * outWidth + x] = source.get(offset)
        }
    }
    return GrayAnalysisImage(outWidth, outHeight, output)
}

data class AnalysisCameraConfiguration(
    val cameraId: String?,
    val previewWidth: Int?,
    val previewHeight: Int?,
    val outputWidth: Int?,
    val outputHeight: Int?,
    val analysisWidth: Int?,
    val analysisHeight: Int?,
    val minFps: Int?,
    val maxFps: Int?
)

data class AnalysisIntrinsics(
    val fx: Double,
    val fy: Double,
    val cx: Double,
    val cy: Double,
    val width: Int,
    val height: Int
)

/** Camera2 capture-result values are optional and paired by sensor timestamp. */
data class AnalysisCaptureMetadata(
    val exposureTimeNs: Long? = null,
    val iso: Int? = null,
    val focusDistanceDiopters: Float? = null,
    val aeState: Int? = null,
    val afState: Int? = null,
    val whiteBalance: Int? = null,
    val faceX:Float?=null, val faceY:Float?=null
)

/** Deferred ownership lets the worker copy an ARCore CPU image without doing pixel work on GL. */
internal interface DeferredAnalysisImage : Closeable {
    fun copyGray(): GrayAnalysisImage
}

/** Missing camera fields stay null; timestamps are camera sensor time in nanoseconds. */
internal data class CameraAnalysisFrame(
    val timestampNs: Long,
    val imageWidth: Int?,
    val imageHeight: Int?,
    val rotationDegrees: Int?,
    val camera: AnalysisCameraConfiguration?,
    val intrinsics: AnalysisIntrinsics?,
    val pose: CameraPose?,
    val trackingState: TrackingState?,
    val image: GrayAnalysisImage?,
    val captureMetadata: AnalysisCaptureMetadata? = null,
    internal val deferredImage: DeferredAnalysisImage? = null,
    val epoch: String = "",
    val mirrored:Boolean=false,
    val imageToView:FloatArray?=null
)
