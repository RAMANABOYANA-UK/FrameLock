package com.framelock.app.capture

import android.graphics.Color
import android.media.MediaMetadataRetriever
import java.io.File

internal object CutFrameEvidence {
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
