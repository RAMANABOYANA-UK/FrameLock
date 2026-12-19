package com.framelock.app.capture

import android.graphics.Color
import android.media.MediaMetadataRetriever
import java.io.File
import android.content.Context
import com.framelock.app.vision.MediaPipeEyelineAnalyzer
import com.framelock.core.model.FrameVisionObservation

internal object CutFrameEvidence {
    fun faces(context: Context, previous: File, previousMs: Long?, next: File, nextMs: Long): CutSuggestion =
        runCatching {
            val analyzer = MediaPipeEyelineAnalyzer(context)
            analyzer.createLandmarker().use { model ->
                fun read(file: File, time: Long?, end: Boolean): FrameVisionObservation? {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(file.path)
                        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: return null
                        if (duration <= 0) return null
                        val timestamp = (time ?: if (end) duration - 1 else 0).coerceIn(0, duration - 1)
                        val width = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
                        val height = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
                        if (width <= 0 || height <= 0) return null
                        val rotation = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                        val (w, h) = if (rotation % 180 == 0) width to height else height to width
                        val scale = minOf(1.0, 640.0 / maxOf(w, h))
                        val bitmap = if (android.os.Build.VERSION.SDK_INT >= 27)
                            reader.getScaledFrameAtTime(timestamp * 1000, MediaMetadataRetriever.OPTION_CLOSEST,
                                (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                        else reader.getFrameAtTime(timestamp * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
                        return bitmap?.let {
                            try { analyzer.observe(model, timestamp, it) } finally { it.recycle() }
                        }
                    } finally { reader.release() }
                }
                faceCutSuggestion(read(previous, previousMs, true), read(next, nextMs, false))
            }
        }.getOrElse { faceCutSuggestion(null, null) }
    fun luma(file: File, timestampMs: Long?, end: Boolean): Double? = runCatching {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(file.path)
            val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: return@runCatching null
            if (duration <= 0) return@runCatching null
            val time = (timestampMs ?: if (end) duration - 1 else 0).coerceIn(0, duration - 1)
            val frame = (if (android.os.Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(time * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 64, 64) else null)
                ?: return@runCatching null
            try {
                var sum = 0.0
                for (y in 0 until frame.height) for (x in 0 until frame.width) {
                    val pixel = frame.getPixel(x, y)
                    sum += .2126 * Color.red(pixel) + .7152 * Color.green(pixel) + .0722 * Color.blue(pixel)
                }
                sum / (255.0 * frame.width * frame.height)
            } finally { frame.recycle() }
        } finally { reader.release() }
    }.getOrNull()
}
