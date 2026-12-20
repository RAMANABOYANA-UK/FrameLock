@file:Suppress("DEPRECATION")

package com.framelock.app.capture

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraManager
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.media.MediaCodecList
import android.media.MediaCodecInfo
import android.util.Range
import android.util.Size
import com.framelock.app.vision.AnalysisIntrinsics
import kotlin.math.abs

internal data class CameraPlan(
    val id: String, val preview: Size, val output: Format, val rotation: Int,
    val fpsRange: Range<Int>?, val hasSmaller: Boolean,
    val analysis: Size? = null,
    val intrinsics: AnalysisIntrinsics? = null, val mirrored:Boolean=false
)

internal fun CameraManager.plan(mode: Mode, display: Int, option: Int, preferredId: String? = null, profile: Profile? = null): CameraPlan {
    CameraDiagnostics.record("Available camera IDs: ${cameraIdList.joinToString()}")
    val id = preferredId ?: cameraIdList.firstOrNull { getCameraCharacteristics(it)[C.LENS_FACING] == C.LENS_FACING_BACK }
        ?: error("No rear camera available")
    val info = getCameraCharacteristics(id)
    CameraDiagnostics.record("Selected camera=$id hardware=${info[C.INFO_SUPPORTED_HARDWARE_LEVEL]}")
    val map = checkNotNull(info[C.SCALER_STREAM_CONFIGURATION_MAP]) { "Camera formats unavailable" }
    val formats = if (mode == Mode.PHOTO) {
        val sizes = map.getOutputSizes(ImageFormat.JPEG).orEmpty().map { Format(it.width, it.height, 0, 0) }
        sizes.filter { it.pixels <= 12_600_000 }.sortedByDescending { it.pixels }
            .ifEmpty { listOfNotNull(sizes.minByOrNull { it.pixels }) }
    } else {
        val camera = id.toIntOrNull()
        val profiles = listOf(CamcorderProfile.QUALITY_1080P, CamcorderProfile.QUALITY_720P,
            CamcorderProfile.QUALITY_480P, CamcorderProfile.QUALITY_LOW).mapNotNull { quality ->
            if (camera == null || !CamcorderProfile.hasProfile(camera, quality)) return@mapNotNull null
            val p = runCatching { CamcorderProfile.get(camera, quality) }.getOrNull() ?: return@mapNotNull null
            if (p.videoCodec != MediaRecorder.VideoEncoder.H264) return@mapNotNull null
            Format(p.videoFrameWidth, p.videoFrameHeight, p.videoFrameRate, p.videoBitRate)
        }
        val sizes = map.getOutputSizes(MediaRecorder::class.java).orEmpty()
        val ranges = info[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty()
        val encoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }
            .mapNotNull { codec ->
                runCatching {
                    val caps = codec.getCapabilitiesForType("video/avc")
                    if (MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface !in caps.colorFormats) null
                    else codec.name to caps.videoCapabilities
                }.getOrNull()
            }
        CameraDiagnostics.record("camera=$id recorderSizes=${sizes.joinToString()} profiles=$profiles AVC=${encoders.map { it.first }}")
        val advertised = ranges.map { it.lower..it.upper }
        val compatible = profiles.filter { advertised.isEmpty() || selectAeRange(it.fps, advertised) != null }
        adaptiveVideoOptions(compatible, sizes.map { it.width to it.height }.toSet(),
            listOf(30, 25, 24, 20, 15).filter { fps -> ranges.any { fps in it } }) { format ->
            val size = Size(format.width, format.height)
            val minimum = runCatching { map.getOutputMinFrameDuration(MediaRecorder::class.java, size) }.getOrDefault(0L)
            val supported = (minimum == 0L || minimum <= 1_000_000_000.0 / format.fps * 1.01) &&
                encoders.any { (_, caps) ->
                    runCatching { caps != null && caps.areSizeAndRateSupported(format.width, format.height, format.fps.toDouble()) &&
                        format.bitrate in caps.bitrateRange }.getOrDefault(false)
                }
            if (!supported) CameraDiagnostics.record("Rejected $format: camera duration or AVC encoder limits")
            supported
        }
    }
    val rate = profile?.let { preferredRate(it, formats.map { f -> f.fps }) }
    val ordered = if (mode == Mode.VIDEO && rate != null) formats.sortedByDescending { it.fps == rate } else formats
    val format = ordered.getOrNull(option) ?: if (mode == Mode.VIDEO && option == 0) {
        val fallback = map.getOutputSizes(SurfaceTexture::class.java).orEmpty().minByOrNull { it.width.toLong() * it.height }
            ?: error("Camera preview unavailable")
        Format(fallback.width, fallback.height, 0, 0)
    } else error("No additional recording quality available")
    val previews = map.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        .filter { it.width <= 1920 && it.height <= 1080 }
    val preview = previews.minByOrNull {
        abs(it.width.toDouble() / it.height - format.ratio) * 10000 + abs(it.width - minOf(1280, format.width))
    } ?: error("No compatible preview")
    val analysis = map.getOutputSizes(ImageFormat.YUV_420_888).orEmpty()
        .filter { it.width <= 640 && it.height <= 480 }
        .maxByOrNull { it.width.toLong() * it.height }
    val calibration = info[C.LENS_INTRINSIC_CALIBRATION]
    val pixelArray = info[C.SENSOR_INFO_PIXEL_ARRAY_SIZE]
    val intrinsics = if (analysis != null && calibration != null && calibration.size >= 4 &&
        pixelArray != null && pixelArray.width > 0 && pixelArray.height > 0) {
        val scaleX = analysis.width.toDouble() / pixelArray.width
        val scaleY = analysis.height.toDouble() / pixelArray.height
        AnalysisIntrinsics(
            calibration[0] * scaleX, calibration[1] * scaleY,
            calibration[2] * scaleX, calibration[3] * scaleY,
            analysis.width, analysis.height
        )
    } else null
    val ranges = info[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES].orEmpty()
    val range = selectAeRange(format.fps,ranges.map { it.lower..it.upper })?.let { Range(it.first,it.last) }
    return CameraPlan(id, preview, format, outputRotation(checkNotNull(info[C.SENSOR_ORIENTATION]), if (info[C.LENS_FACING] == C.LENS_FACING_FRONT) -display else display),
        range, option + 1 < formats.size, analysis, intrinsics, info[C.LENS_FACING]==C.LENS_FACING_FRONT)
}
