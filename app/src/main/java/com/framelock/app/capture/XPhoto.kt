package com.framelock.app.capture

import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CaptureRequest as R
import android.util.Size
import androidx.camera.camera2.interop.*
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*

internal fun photoSelector(maximum: Boolean) = ResolutionSelector.Builder()
    .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
    .setResolutionFilter { sizes, _ ->
        val sorted = sizes.sortedByDescending { it.width.toLong()*it.height }
        if (maximum) sorted else sorted.filter { it.width.toLong()*it.height <= 50_000_000 }
            .ifEmpty { sorted.takeLast(1) }
    }.build()

@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
internal fun still(info: CameraInfo, maximum: Boolean, safe: Boolean): ImageCapture {
    val builder = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
        .setJpegQuality(100)
    if (!safe) {
        builder.setResolutionSelector(photoSelector(maximum))
        if (ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR in
            ImageCapture.getImageCaptureCapabilities(info).supportedOutputFormats)
            builder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
        val camera = Camera2CameraInfo.from(info)
        val extra = Camera2Interop.Extender(builder)
        fun mode(key: R.Key<Int>, available: C.Key<IntArray>, wanted: Int) {
            val supported = stillProcessingMode(camera.getCameraCharacteristic(available),wanted)
            if (supported != null) extra.setCaptureRequestOption(key,supported)
            CameraDiagnostics.record("${key.name} requested=${supported ?: "unavailable"}")
        }
        mode(R.EDGE_MODE,C.EDGE_AVAILABLE_EDGE_MODES,R.EDGE_MODE_HIGH_QUALITY)
        mode(R.NOISE_REDUCTION_MODE,C.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES,R.NOISE_REDUCTION_MODE_HIGH_QUALITY)
        mode(R.HOT_PIXEL_MODE,C.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES,R.HOT_PIXEL_MODE_HIGH_QUALITY)
        mode(R.COLOR_CORRECTION_ABERRATION_MODE,C.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES,R.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY)
    }
    return builder.build()
}
