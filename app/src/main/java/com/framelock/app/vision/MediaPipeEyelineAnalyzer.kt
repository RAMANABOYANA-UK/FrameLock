package com.framelock.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.framelock.core.model.FrameVisionObservation
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.atan2

/**
 * On-device MediaPipe Face Landmarker post-take sampler (Member 2).
 *
 * Samples frames locally from the recorded video URI—no video frames ever leave the phone.
 * Requires `face_landmarker.task` in `app/src/main/assets/`.
 */
class MediaPipeEyelineAnalyzer(
    private val context: Context,
    private val modelAssetPath: String = "face_landmarker.task"
) {
    companion object {
        private const val TAG = "MediaPipeEyeline"

        /**
         * Sign calibration multiplier for Moto Edge 50:
         * +1.0 assumes positive atan2(r02, r22) means looking toward frame-right.
         * Flip to -1.0 if physical right/left calibration clips read reversed.
         */
        private const val YAW_SIGN = 1.0
    }

    internal fun createLandmarker() = createModel(Delegate.CPU)

    internal fun observe(model: FaceLandmarker, time: Long, bitmap: Bitmap): FrameVisionObservation {
        val image = BitmapImageBuilder(bitmap).build()
        try {
            val result = model.detect(image)
            // Multiple faces are ambiguous in a single-subject shot. Never guess the target.
            val face = result.faceLandmarks().singleOrNull()
            if (face.isNullOrEmpty()) return FrameVisionObservation(time, false)
            val left = face.minOf { it.x() }.toDouble()
            val right = face.maxOf { it.x() }.toDouble()
            val top = face.minOf { it.y() }.toDouble()
            val bottom = face.maxOf { it.y() }.toDouble()
            return FrameVisionObservation(
                time, true,
                result.facialTransformationMatrixes().orElse(emptyList()).firstOrNull()?.let(::extractHeadYawDegrees),
                (bottom - top).coerceIn(0.0, 1.0),
                ((left + right) / 2).coerceIn(0.0, 1.0),
                ((top + bottom) / 2).coerceIn(0.0, 1.0)
            )
        } finally {
            image.close()
        }
    }

    internal fun createModel(delegate: Delegate, model: ByteBuffer? = null): FaceLandmarker = NativeVision.create {
        val base = BaseOptions.builder().setDelegate(delegate)
        if (model == null) base.setModelAssetPath(modelAssetPath)
        else base.setModelAssetBuffer(model)
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(base.build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(2)
            .setOutputFacialTransformationMatrixes(true)
            .build()

        FaceLandmarker.createFromOptions(context, options)
    }

    internal fun detect(landmarker: FaceLandmarker, bitmap: Bitmap, timed: ((Long) -> Unit)? = null) =
        BitmapImageBuilder(bitmap).build().use { image ->
            val start = System.nanoTime()
            val result = landmarker.detect(image)
            timed?.invoke(System.nanoTime() - start)
            result
        }

    suspend fun analyzeVideoFrames(
        videoUri: Uri,
        sampleCount: Int = 8
    ): List<FrameVisionObservation> = withContext(Dispatchers.Default) {
        val retriever = MediaMetadataRetriever()
        val landmarker = createModel(Delegate.CPU)

        try {
            retriever.setDataSource(context, videoUri)
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(1L)
                ?: 1000L

            val count = sampleCount.coerceAtLeast(1)
            val stepMs = (durationMs / (count + 1)).coerceAtLeast(100L)

            (1..count).mapNotNull { index ->
                val timestampMs = (index * stepMs).coerceAtMost(durationMs)
                val bitmap = retriever.getFrameAtTime(
                    timestampMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST
                ) ?: return@mapNotNull null

                try {
                    val result = detect(landmarker, bitmap)
                    val landmarks = result.faceLandmarks().firstOrNull()
                    if (landmarks.isNullOrEmpty()) {
                        Log.d(TAG, "Frame ${timestampMs}ms: no face detected")
                        FrameVisionObservation(
                            timestampMs = timestampMs,
                            faceDetected = false
                        )
                    } else {
                        var minX = 1.0
                        var maxX = 0.0
                        var minY = 1.0
                        var maxY = 0.0
                        for (pt in landmarks) {
                            val x = pt.x().toDouble()
                            val y = pt.y().toDouble()
                            if (x < minX) minX = x
                            if (x > maxX) maxX = x
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }

                        val matrix = result.facialTransformationMatrixes()
                            .orElse(emptyList())
                            .firstOrNull()
                        val yawDegrees = matrix?.let { extractHeadYawDegrees(it) }
                        Log.d(
                            TAG,
                            String.format(
                                Locale.US,
                                "Frame %dms: yaw=%s",
                                timestampMs,
                                yawDegrees?.let { String.format(Locale.US, "%+.1f deg", it) } ?: "null"
                            )
                        )

                        FrameVisionObservation(
                            timestampMs = timestampMs,
                            faceDetected = true,
                            headYawDegrees = yawDegrees,
                            faceHeightRatio = (maxY - minY).coerceIn(0.0, 1.0),
                            faceCenterX = ((minX + maxX) / 2.0).coerceIn(0.0, 1.0),
                            faceCenterY = ((minY + maxY) / 2.0).coerceIn(0.0, 1.0)
                        )
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            runCatching { retriever.release() }
            runCatching { landmarker.close() }
        }
    }

    /**
     * Converts MediaPipe's 4x4 column-major facial transformation matrix into signed yaw degrees:
     * +yaw = subject looking screen-right (LEFT_TO_RIGHT),
     * -yaw = subject looking screen-left (RIGHT_TO_LEFT).
     */
    internal fun extractHeadYawDegrees(matrix4x4: FloatArray): Double? {
        if (matrix4x4.size < 16) return null
        val r02 = matrix4x4[8].toDouble()
        val r22 = matrix4x4[10].toDouble()
        return Math.toDegrees(atan2(r02, r22)) * YAW_SIGN
    }
}
