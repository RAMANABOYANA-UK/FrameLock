package com.framelock.app.ar

import android.view.Surface
import com.framelock.app.vision.AnalysisCameraConfiguration
import com.framelock.app.vision.AnalysisIntrinsics
import com.framelock.app.vision.CameraAnalysisFrame
import com.framelock.app.vision.DeferredAnalysisImage
import com.framelock.app.vision.LatestFrameAnalysisPipeline
import com.framelock.app.vision.sampleGrayPlane
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState as ArTrackingState
import com.google.ar.core.exceptions.NotTrackingException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.ResourceExhaustedException

/** Copies a timestamp-matched, reduced ARCore luma image before releasing the frame-owned image. */
internal class ArCoreAnalysisSource(
    private val pipeline: LatestFrameAnalysisPipeline<CameraAnalysisFrame>,
    private val minimumIntervalNs: Long = 200_000_000L
) {
    private val mapper = CameraPoseMapper()
    private var lastAttemptNs = Long.MIN_VALUE

    fun onFrame(frame: Frame, session: Session, displayRotation: Int, sensorOrientationDegrees: Int?) {
        if (frame.timestamp == 0L ||
            (lastAttemptNs != Long.MIN_VALUE && frame.timestamp >= lastAttemptNs &&
                frame.timestamp - lastAttemptNs < minimumIntervalNs)) return
        lastAttemptNs = frame.timestamp

        val camera = frame.camera
        val pose = runCatching { mapper.fromFrame(frame) }.getOrNull()
        val tracking = pose?.trackingState ?: when (camera.trackingState) {
            ArTrackingState.TRACKING -> com.framelock.core.model.TrackingState.TRACKING
            ArTrackingState.PAUSED -> com.framelock.core.model.TrackingState.PAUSED
            else -> com.framelock.core.model.TrackingState.LOST
        }
        val image = try {
            frame.acquireCameraImage()
        } catch (_: NotYetAvailableException) {
            return
        } catch (_: NotTrackingException) {
            return
        } catch (_: ResourceExhaustedException) {
            return
        } catch (_: IllegalStateException) {
            return
        }
        if (image.timestamp != frame.timestamp) {
            image.close()
            return
        }

        val input = try {
            val luma = image.planes[0]
            val lease = object : DeferredAnalysisImage {
                override fun copyGray() = sampleGrayPlane(
                    luma.buffer, image.width, image.height, luma.rowStride, luma.pixelStride
                )
                override fun close() = image.close()
            }
            val config = session.cameraConfig
            val intr = camera.imageIntrinsics
            val imageToView=FloatArray(6)
            frame.transformCoordinates2d(com.google.ar.core.Coordinates2d.IMAGE_NORMALIZED,
                floatArrayOf(0f,0f,1f,0f,0f,1f),com.google.ar.core.Coordinates2d.VIEW_NORMALIZED,imageToView)
            CameraAnalysisFrame(
            timestampNs = image.timestamp,
            imageWidth = image.width,
            imageHeight = image.height,
            rotationDegrees = sensorOrientationDegrees?.let {
                imageRotationDegrees(it, displayRotationDegrees(displayRotation))
            },
            camera = AnalysisCameraConfiguration(
                cameraId = config.cameraId,
                previewWidth = config.textureSize.width,
                previewHeight = config.textureSize.height,
                outputWidth = config.imageSize.width,
                outputHeight = config.imageSize.height,
                analysisWidth = image.width,
                analysisHeight = image.height,
                minFps = config.fpsRange.lower,
                maxFps = config.fpsRange.upper
            ),
            intrinsics = AnalysisIntrinsics(
                intr.focalLength[0].toDouble(), intr.focalLength[1].toDouble(),
                intr.principalPoint[0].toDouble(), intr.principalPoint[1].toDouble(),
                intr.imageDimensions[0], intr.imageDimensions[1]
            ),
            pose = pose,
            trackingState = tracking,
            image = null,
            epoch = com.framelock.app.vision.VisualAnalysisRuntime.epoch,
            imageToView=imageToView,
            deferredImage = lease
            )
        } catch (_: Exception) {
            image.close()
            return
        }
        pipeline.offer(input)
    }

    private fun displayRotationDegrees(rotation: Int) = when (rotation) {
        Surface.ROTATION_90 -> 90
        Surface.ROTATION_180 -> 180
        Surface.ROTATION_270 -> 270
        else -> 0
    }
}

internal fun imageRotationDegrees(sensorOrientationDegrees: Int, displayRotationDegrees: Int): Int =
    (sensorOrientationDegrees - displayRotationDegrees + 360) % 360
