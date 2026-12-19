package com.framelock.app.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker

/** Runs locally using the bundled Lite model. No world-space position is inferred from model depth. */
internal class BodyLandmarker(context:Context):AutoCloseable {
    private val model=NativeVision.create { PoseLandmarker.createFromOptions(context,PoseLandmarker.PoseLandmarkerOptions.builder()
        .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").setDelegate(Delegate.CPU).build())
        .setRunningMode(RunningMode.IMAGE).setNumPoses(2).setMinPoseDetectionConfidence(.65f)
        .setMinPosePresenceConfidence(.65f).build()) }

    fun observe(bitmap:Bitmap,rotation:Int,transform:FloatArray):BodyGeometry? =
        BitmapImageBuilder(bitmap).build().use { image ->
            val pose=model.detect(image).landmarks().singleOrNull() ?: return@use null
            bodyGeometry(pose.map { VisibleLandmark(Mark(it.x(),it.y()),it.visibility().orElse(0f),it.presence().orElse(0f)) },
                rotation,transform)
        }

    override fun close() { model.close() }
}
