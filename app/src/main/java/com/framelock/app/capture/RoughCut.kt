package com.framelock.app.capture

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.media.MediaMetadataRetriever
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.*
import java.io.File

internal object RoughCut {
    data class Clip(val file: File, val startMs: Long, val endMs: Long?) {
        init { require(startMs >= 0 && (endMs == null || endMs > startMs)) }
    }

    /** Transformer normalizes mixed source video and preserves audio, adding silence for silent clips. */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun export(context: Context, clips: List<Clip>, output: File, cancelled: () -> Boolean,
               progress: (Int) -> Unit, width: Int = 720, landscape: Boolean = false, completed: (Result<Unit>) -> Unit) {
        require(Looper.myLooper() == Looper.getMainLooper())
        require(clips.isNotEmpty())
        val scratch = File(output.parentFile, output.name + ".part.mp4")
        val handler = Handler(Looper.getMainLooper())
        val holder = ProgressHolder()
        var done = false
        lateinit var transformer: Transformer
        fun finish(result: Result<Unit>) {
            if (done) return
            done = true
            if (scratch.exists()) scratch.delete()
            completed(result)
        }
        try {
            val items = clips.map { clip ->
                require(clip.file.isFile) { "A selected take is missing" }
                val trim = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(clip.startMs)
                clip.endMs?.let(trim::setEndPositionMs)
                val item = MediaItem.Builder().setUri(Uri.fromFile(clip.file))
                    .setClippingConfiguration(trim.build()).build()
                EditedMediaItem.Builder(item).setEffects(Effects(emptyList(), listOf(
                    Presentation.createForWidthAndHeight(
                        if (landscape) width * 16 / 9 else width,
                        if (landscape) width else width * 16 / 9,
                        Presentation.LAYOUT_SCALE_TO_FIT)
                ))).build()
            }
            val composition = Composition.Builder(EditedMediaItemSequence(items))
                .experimentalSetForceAudioTrack(true)
                .setTransmuxAudio(false).setTransmuxVideo(false).build()
            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        val result = runCatching {
                            check(!cancelled()) { "Export cancelled" }
                            val metadata = MediaMetadataRetriever()
                            try {
                                metadata.setDataSource(scratch.path)
                                check(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") { "Export has no video track" }
                                check(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes") { "Export has no audio track" }
                                check((metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) > 0)
                            } finally { metadata.release() }
                            check(scratch.renameTo(output)) { "Could not save film" }
                            progress(100)
                        }
                        finish(result)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        finish(Result.failure(exportException))
                    }
                }).build()
            transformer.start(composition, scratch.path)
            handler.post(object : Runnable {
                override fun run() {
                    if (done) return
                    if (cancelled()) {
                        transformer.cancel()
                        finish(Result.failure(IllegalStateException("Export cancelled")))
                        return
                    }
                    if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress)
                    handler.postDelayed(this, 250)
                }
            })
        } catch (error: Exception) { finish(Result.failure(error)) }
    }
}
