package com.framelock.app.capture

import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.camera.extensions.ExtensionMode
import androidx.camera.video.Quality
import java.io.File
import kotlin.math.roundToInt

internal fun requestedVideoQuality(quality: Quality): VideoQuality? = when (quality) {
    Quality.UHD -> VideoQuality.UHD
    Quality.FHD -> VideoQuality.FHD
    Quality.HD -> VideoQuality.HD
    Quality.SD -> VideoQuality.SD
    else -> null
}

internal fun extensionName(mode: Int): String = when (mode) {
    ExtensionMode.NIGHT -> "Night"
    ExtensionMode.HDR -> "HDR"
    ExtensionMode.AUTO -> "Auto"
    else -> "OEM extension"
}

/** Read track metadata without decoding any frames. Missing fields stay unknown. */
internal fun readCaptureFile(file: File): CaptureActual? = runCatching {
    if (file.extension == "jpg") {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0)
            CaptureActual(photoSize = CaptureSize(bounds.outWidth,bounds.outHeight), finalized = true)
        else null
    } else {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val formats = (0 until extractor.trackCount).map(extractor::getTrackFormat)
            val videoIndex = formats.indexOfFirst { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            if (videoIndex < 0) null else {
                val video = formats[videoIndex]
                val sampledFps = runCatching {
                    extractor.selectTrack(videoIndex)
                    val timestamps = mutableListOf<Long>()
                    while (timestamps.size < 121 && extractor.sampleTime >= 0) {
                        timestamps.add(extractor.sampleTime)
                        if (!extractor.advance()) break
                    }
                    val spanUs = (timestamps.maxOrNull() ?: 0) - (timestamps.minOrNull() ?: 0)
                    if (timestamps.size >= 8 && spanUs > 0) (timestamps.size - 1) * 1_000_000.0 / spanUs else null
                }.getOrNull()
                val fps = runCatching { video.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble() }
                    .recoverCatching { video.getFloat(MediaFormat.KEY_FRAME_RATE).toDouble() }.getOrNull()
                val hdr = when (runCatching { video.getInteger(MediaFormat.KEY_COLOR_TRANSFER) }.getOrNull()) {
                    MediaFormat.COLOR_TRANSFER_HLG, MediaFormat.COLOR_TRANSFER_ST2084 -> true
                    MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> false
                    else -> null
                }
                CaptureActual(
                    videoSize = CaptureSize(video.getInteger(MediaFormat.KEY_WIDTH),video.getInteger(MediaFormat.KEY_HEIGHT)),
                    fps = (sampledFps ?: fps)?.takeIf { it.isFinite() && it in 1.0..1000.0 }?.roundToInt(),
                    fpsSampled = sampledFps != null,
                    hdr = hdr, audio = formats.any { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true },
                    finalized = true
                )
            }
        } finally { extractor.release() }
    }
}.getOrNull()

internal fun CaptureActual.withFileEvidence(file: CaptureActual?): CaptureActual =
    if (file == null) this else copy(photoSize = file.photoSize ?: photoSize,
        videoSize = file.videoSize ?: videoSize, fps = file.fps, fpsSampled = file.fpsSampled, hdr = file.hdr ?: hdr,
        audio = file.audio ?: audio, finalized = true)
