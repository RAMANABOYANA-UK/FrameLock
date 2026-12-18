@file:Suppress("DEPRECATION")

package com.framelock.app.capture

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraManager
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.util.Range
import android.util.Size
import kotlin.math.abs

internal data class CameraPlan(
    val id: String, val preview: Size, val output: Format, val rotation: Int,
    val fpsRange: Range<Int>?, val hasSmaller: Boolean
)

internal fun CameraManager.plan(mode: Mode, display: Int, option: Int): CameraPlan {
    val id = cameraIdList.firstOrNull { getCameraCharacteristics(it)[C.LENS_FACING] == C.LENS_FACING_BACK }
        ?: error("No rear camera available")
    val info = getCameraCharacteristics(id)
    val map = checkNotNull(info[C.SCALER_STREAM_CONFIGURATION_MAP]) { "Camera formats unavailable" }
    val formats = if (mode == Mode.PHOTO) {
        val sizes = map.getOutputSizes(ImageFormat.JPEG).orEmpty().map { Format(it.width, it.height, 0, 0) }
        sizes.filter { it.pixels <= 12_600_000 }.sortedByDescending { it.pixels }
            .ifEmpty { listOfNotNull(sizes.minByOrNull { it.pixels }) }
    } else {
        val camera = id.toIntOrNull() ?: error("No compatible camera profile ID")
        val profiles = listOf(CamcorderProfile.QUALITY_1080P, CamcorderProfile.QUALITY_720P,
            CamcorderProfile.QUALITY_480P, CamcorderProfile.QUALITY_LOW).mapNotNull { quality ->
            if (!CamcorderProfile.hasProfile(camera, quality)) return@mapNotNull null
            val p = runCatching { CamcorderProfile.get(camera, quality) }.getOrNull() ?: return@mapNotNull null
            if (p.videoCodec != MediaRecorder.VideoEncoder.H264) return@mapNotNull null
            Format(p.videoFrameWidth, p.videoFrameHeight, p.videoFrameRate, p.videoBitRate)
        }
        videoOptions(profiles, map.getOutputSizes(MediaRecorder::class.java).orEmpty().map { it.width to it.height }.toSet())
    }
    val format = formats.getOrNull(option) ?: error("No compatible ${mode.name.lowercase()} format")
    val previews = map.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        .filter { it.width <= 1920 && it.height <= 1080 }
    val preview = previews.minByOrNull {
        abs(it.width.toDouble() / it.height - format.ratio) * 10000 + abs(it.width - minOf(1280, format.width))
    } ?: error("No compatible preview")
    val range = info[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty()
        .filter { it.upper == format.fps }.maxByOrNull { it.lower }
    return CameraPlan(id, preview, format, outputRotation(checkNotNull(info[C.SENSOR_ORIENTATION]), display),
        range, option + 1 < formats.size)
}
