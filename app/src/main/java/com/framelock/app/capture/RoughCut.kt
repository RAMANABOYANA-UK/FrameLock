package com.framelock.app.capture

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaCodec
import java.io.File
import java.nio.ByteBuffer

/** Lossless cuts for compatible AVC tracks. Reject incompatible streams before publishing. */
internal object RoughCut {
    data class Clip(val file: File, val startMs: Long, val endMs: Long?)
    private fun videoTrack(extractor: MediaExtractor): Int = (0 until extractor.trackCount).firstOrNull {
        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
    } ?: error("A selected take has no video track")

    private fun signature(format: MediaFormat): List<Any?> {
        val keys = listOf(MediaFormat.KEY_WIDTH, MediaFormat.KEY_HEIGHT, MediaFormat.KEY_ROTATION)
        return listOf(format.getString(MediaFormat.KEY_MIME)) +
            keys.map { if (format.containsKey(it)) format.getInteger(it) else 0 } +
            listOf("csd-0", "csd-1").map { key ->
                format.getByteBuffer(key)?.duplicate()?.let { b -> ByteArray(b.remaining()).also { b.get(it) }.toList() }
            }
    }

    fun export(clips: List<Clip>, output: File, cancelled: () -> Boolean, progress: (Int) -> Unit) {
        require(clips.isNotEmpty())
        val scratch = File(output.parentFile, output.name + ".part")
        var muxer: MediaMuxer? = null
        try {
            var expected: List<Any?>? = null
            var track = -1
            var offset = 0L
            clips.forEachIndexed { index, clip ->
                check(!cancelled()) { "Export cancelled" }
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(clip.file.path)
                    val source = videoTrack(extractor)
                    val format = extractor.getTrackFormat(source)
                    val key = signature(format)
                    if (expected == null) {
                        expected = key
                        muxer = MediaMuxer(scratch.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
                        muxer!!.setOrientationHint(rotation)
                        track = muxer!!.addTrack(format)
                        muxer!!.start()
                    } else check(key == expected) { "Takes use different video settings. Retake with the same quality and orientation." }
                    extractor.selectTrack(source)
                    extractor.seekTo(clip.startMs * 1000, MediaExtractor.SEEK_TO_NEXT_SYNC)
                    val first = extractor.sampleTime
                    check(first >= 0) { "Trim contains no keyframe" }
                    val buffer = ByteBuffer.allocateDirect(16 * 1024 * 1024)
                    val info = MediaCodec.BufferInfo()
                    var last = offset - 1
                    while (extractor.sampleTime >= 0 && (clip.endMs == null || extractor.sampleTime < clip.endMs * 1000)) {
                        check(!cancelled()) { "Export cancelled" }
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        val time = offset + extractor.sampleTime - first
                        check(time > last) { "This video uses unsupported timestamp ordering" }
                        info.set(0, size, time, if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        muxer!!.writeSampleData(track, buffer, info)
                        last = time
                        extractor.advance()
                    }
                    check(last >= offset) { "Trim contains no video" }
                    val fps = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) format.getInteger(MediaFormat.KEY_FRAME_RATE).coerceAtLeast(1) else 30
                    offset = last + 1_000_000 / fps
                } finally { extractor.release() }
                progress((index + 1) * 100 / clips.size)
            }
            muxer!!.stop()
            muxer!!.release()
            muxer = null
            check(scratch.length() > 0 && scratch.renameTo(output)) { "Could not save film" }
        } finally {
            runCatching { muxer?.release() }
            if (scratch.exists()) scratch.delete()
        }
    }
}
