package com.framelock.app.vision

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Debug
import android.util.Log
import com.google.mediapipe.tasks.core.Delegate
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.timer
import kotlin.coroutines.coroutineContext

private const val TAG = "EyelineBenchmark"

internal data class BenchmarkResult(
    val requested: Delegate,
    val actual: Delegate,
    val fps: Double,
    val frames: Int,
    val loadMs: Double,
    val inference: TimingStats,
    val totalMs: Double,
    val peakPssKb: Long
) {
    private fun ms(value: Double) = String.format(Locale.US, "%.3f", value)
    val status get() = if (requested == actual) actual.name else "GPU failed → CPU fallback"
    fun summary() = "$status · $frames frames at $fps samples/s\n" +
        "Load ${ms(loadMs)} ms · Total ${ms(totalMs)} ms\n" +
        "Inference median ${ms(inference.medianMs)} ms · p95 ${ms(inference.p95Ms)} ms\n" +
        "Peak sampled app PSS $peakPssKb KiB"

    fun csv() = listOf(requested, actual, requested != actual, fps, frames, ms(loadMs),
        ms(inference.medianMs), ms(inference.p95Ms), ms(totalMs), peakPssKb).joinToString(",")
}

private class GpuFailure(cause: Throwable) : Exception(cause)

// Only delegate creation, execution and shutdown errors justify switching backends.
private inline fun <T> onDelegate(delegate: Delegate, operation: () -> T): T {
    try {
        return operation()
    } catch (error: Throwable) {
        if (delegate != Delegate.GPU || (error !is RuntimeException && error !is LinkageError)) throw error
        throw GpuFailure(error)
    }
}

internal class EyelineBenchmark(private val context: Context) {
    private val analyzer = MediaPipeEyelineAnalyzer(context)

    // The document picker accepts any file type, including accidentally selected videos.
    private fun readModel(uri: Uri): ByteBuffer {
        val descriptor = checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r"))
        return descriptor.use {
            val size = it.length
            require(size in 1L..32L * 1024 * 1024) {
                "Select a local face_landmarker.task with a known size up to 32 MiB."
            }
            val buffer = ByteBuffer.allocateDirect(size.toInt())
            Channels.newChannel(it.createInputStream()).use { channel ->
                while (buffer.hasRemaining()) check(channel.read(buffer) > 0) { "Incomplete model file" }
            }
            buffer.apply { rewind() }
        }
    }

    // Called on Dispatchers.IO. Each pass stays on one thread for GPU context affinity.
    suspend fun run(video: Uri, modelUri: Uri?, fps: Double): String {
        require(fps in 0.1..60.0)
        val cpu = measure(video, modelUri, fps, Delegate.CPU)
        Log.i(TAG, cpu.summary())
        val gpu = try {
            measure(video, modelUri, fps, Delegate.GPU)
        } catch (failure: GpuFailure) {
            coroutineContext.ensureActive()
            Log.w(TAG, "GPU failed, restarting on CPU", failure)
            measure(video, modelUri, fps, Delegate.CPU).copy(requested = Delegate.GPU)
        }
        Log.i(TAG, gpu.summary())
        val file = File(context.getExternalFilesDir(null) ?: context.filesDir,
            "eyeline-${System.currentTimeMillis()}.csv")
        file.writeText("requested,actual,fallback,samples_per_s,frames,load_ms,median_ms,p95_ms,total_ms,peak_app_pss_kib\n" +
            cpu.csv() + "\n" + gpu.csv() + "\n")
        Log.i(TAG, "CSV ${file.absolutePath}")
        return cpu.summary() + "\n\n" + gpu.summary() + "\n\nCSV\n" + file.absolutePath
    }

    private suspend fun measure(video: Uri, modelUri: Uri?, fps: Double, delegate: Delegate): BenchmarkResult {
        val times = mutableListOf<Long>()
        val peak = AtomicLong(Debug.getPss())
        val retriever = MediaMetadataRetriever()
        val sampler = timer("Eyeline PSS", daemon = true, period = 100L) {
            peak.accumulateAndGet(Debug.getPss(), ::maxOf)
        }
        val start = System.nanoTime()
        val loadMs: Double
        try {
            retriever.setDataSource(context, video)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0 } ?: error("Video duration unavailable")
            val loading = System.nanoTime()
            val buffer = modelUri?.let(::readModel)
            val model = onDelegate(delegate) { analyzer.createModel(delegate, buffer) }
            loadMs = (System.nanoTime() - loading) / 1e6
            try {
                var index = 0L
                while (true) {
                    coroutineContext.ensureActive()
                    val us = (index++ * 1_000_000.0 / fps).toLong()
                    if (us >= duration * 1000L) break
                    val bitmap = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: error("Could not decode video at ${us / 1000} ms")
                    try {
                        onDelegate(delegate) { analyzer.detect(model, bitmap) { times.add(it) } }
                    } finally {
                        bitmap.recycle()
                    }
                }
                peak.accumulateAndGet(Debug.getPss(), ::maxOf)
            } finally {
                onDelegate(delegate) { model.close() }
            }
        } finally {
            sampler.cancel()
            retriever.release()
        }
        val elapsed = (System.nanoTime() - start) / 1e6
        return BenchmarkResult(delegate, delegate, fps, times.size, loadMs, timingStats(times), elapsed, peak.get())
    }
}
