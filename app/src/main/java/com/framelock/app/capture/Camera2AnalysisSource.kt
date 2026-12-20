package com.framelock.app.capture

import android.hardware.camera2.CaptureResult
import android.media.Image
import android.media.ImageReader
import com.framelock.app.vision.AnalysisCameraConfiguration
import com.framelock.app.vision.AnalysisCaptureMetadata
import com.framelock.app.vision.CameraAnalysisFrame
import com.framelock.app.vision.LatestFrameAnalysisPipeline
import com.framelock.app.vision.TimestampMetadataCache
import com.framelock.app.vision.sampleGrayPlane

/** Associates Camera2 results by SENSOR_TIMESTAMP and copies only a bounded grayscale image. */
internal class Camera2AnalysisSource(
    private val pipeline: LatestFrameAnalysisPipeline<CameraAnalysisFrame>,
    private val minimumIntervalNs: Long = 200_000_000L
) {
    private val metadata = TimestampMetadataCache<AnalysisCaptureMetadata>()
    private var lastImageTimestampNs = Long.MIN_VALUE

    fun onCaptureResult(result: CaptureResult, plan:CameraPlan?=null) {
        val crop=result[CaptureResult.SCALER_CROP_REGION]
        val face=result[CaptureResult.STATISTICS_FACES]?.filter { it.score>=65 }?.maxByOrNull { it.score }?.bounds
        val mark=if (plan!=null && crop!=null && face!=null && crop.width()>0 && crop.height()>0)
            com.framelock.app.vision.previewMark((face.exactCenterX()-crop.left)/crop.width(),(face.exactCenterY()-crop.top)/crop.height(),
                crop.width().toFloat()/crop.height(),plan.preview.width.toFloat()/plan.preview.height,plan.rotation,plan.mirrored)
                .takeIf { it.x in 0f..1f && it.y in 0f..1f } else null
        val timestamp = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
        metadata.put(timestamp, AnalysisCaptureMetadata(
            exposureTimeNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME),
            iso = result.get(CaptureResult.SENSOR_SENSITIVITY),
            focusDistanceDiopters = result.get(CaptureResult.LENS_FOCUS_DISTANCE),
            aeState = result.get(CaptureResult.CONTROL_AE_STATE),
            afState = result.get(CaptureResult.CONTROL_AF_STATE),
            whiteBalance = result.get(CaptureResult.CONTROL_AWB_MODE),faceX=mark?.x,faceY=mark?.y
        ))
    }

    fun onImage(reader: ImageReader, plan: CameraPlan, intervalNs: Long = minimumIntervalNs) {
        var image: Image? = null
        try {
            image = reader.acquireLatestImage() ?: return
            accept(image,plan,intervalNs)
        } finally {
            image?.close()
        }
    }

    fun accept(image: Image, plan: CameraPlan, intervalNs: Long = minimumIntervalNs) {
            if (lastImageTimestampNs != Long.MIN_VALUE && image.timestamp >= lastImageTimestampNs &&
                image.timestamp - lastImageTimestampNs < maxOf(intervalNs,minimumIntervalNs)) return
            lastImageTimestampNs = image.timestamp
            val y = image.planes[0]
            val config = AnalysisCameraConfiguration(
                cameraId = plan.id,
                previewWidth = plan.preview.width,
                previewHeight = plan.preview.height,
                outputWidth = plan.output.width,
                outputHeight = plan.output.height,
                analysisWidth = image.width,
                analysisHeight = image.height,
                minFps = plan.fpsRange?.lower,
                maxFps = plan.fpsRange?.upper
            )
            pipeline.offer(CameraAnalysisFrame(
                timestampNs = image.timestamp,
                imageWidth = image.width,
                imageHeight = image.height,
                rotationDegrees = plan.rotation, mirrored=plan.mirrored,
                camera = config,
                intrinsics = plan.intrinsics,
                pose = null,
                trackingState = null,
                image = sampleGrayPlane(y.buffer, image.width, image.height,
                    y.rowStride, y.pixelStride),
                captureMetadata = metadata.take(image.timestamp)
            ))
    }

    fun discard(reader: ImageReader) {
        reader.acquireLatestImage()?.close()
    }
}
