package com.framelock.app.vision

import java.io.Closeable
import com.framelock.app.ar.gl.guide
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean

data class AnalysisPipelineStats(
    val submitted: Long,
    val processed: Long,
    val dropped: Long,
    val failed: Long
)

/**
 * One worker and one waiting frame. New input replaces stale queued work; callers never wait for
 * inference. Stop invalidates queued/in-flight results from the previous lifecycle generation.
 */
internal class LatestFrameAnalysisPipeline<R> internal constructor(
    private val analyze: (CameraAnalysisFrame) -> R,
    private val onResult: (CameraAnalysisFrame, R) -> Unit = { _, _ -> }
) : Closeable {
    private data class Pending(val generation: Long, val frame: CameraAnalysisFrame)
    private interface DisposableTask : Runnable { fun discard() }

    private inner class WorkItem(private val pending: Pending) : DisposableTask {
        private val released = AtomicBoolean(false)

        override fun discard() = releaseImage()

        private fun releaseImage() {
            if (released.compareAndSet(false, true)) runCatching { pending.frame.deferredImage?.close() }
        }

        override fun run() {
            try {
                val validBefore = synchronized(gate) { running && generation == pending.generation }
                if (!validBefore) return
                val ready = pending.frame.copy(
                    image = pending.frame.image ?: pending.frame.deferredImage?.copyGray(),
                    deferredImage = null
                )
                val result = analyze(ready)
                processed.incrementAndGet()
                val validAfter = synchronized(gate) { running && generation == pending.generation }
                if (validAfter) onResult(ready, result)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: Exception) {
                failed.incrementAndGet()
            } finally {
                releaseImage()
            }
        }
    }

    private val gate = Any()
    private val queue = ArrayBlockingQueue<Runnable>(1)
    private val submitted = AtomicLong()
    private val processed = AtomicLong()
    private val dropped = AtomicLong()
    private val failed = AtomicLong()
    private var generation = 0L
    private var running = false
    private var closed = false
    private val worker = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, queue,
        { task -> Thread(task, "FrameLock visual analysis").apply { isDaemon = true } }
    )

    internal fun start() = synchronized(gate) {
        check(!closed) { "Analysis pipeline is closed" }
        generation++
        running = true
        worker.prestartCoreThread()
    }

    internal fun stop() = synchronized(gate) {
        if (!running) return@synchronized
        running = false
        generation++
        discardQueued()
    }

    /** Returns false when lifecycle is stopped. A true return can still be dropped if superseded. */
    internal fun offer(frame: CameraAnalysisFrame): Boolean = synchronized(gate) {
        if (!running || closed) {
            runCatching { frame.deferredImage?.close() }
            return@synchronized false
        }
        submitted.incrementAndGet()
        val token = generation
        val task = WorkItem(Pending(token, frame))

        if (!queue.offer(task)) {
            (queue.poll() as? DisposableTask)?.discard()
            dropped.incrementAndGet()
            if (!queue.offer(task)) {
                dropped.incrementAndGet()
                task.discard()
                return@synchronized false
            }
        }
        true
    }

    internal fun stats() = AnalysisPipelineStats(submitted.get(), processed.get(), dropped.get(), failed.get())

    override fun close() = synchronized(gate) {
        if (closed) return@synchronized
        running = false
        closed = true
        generation++
        discardQueued()
        worker.shutdownNow()
    }

    private fun discardQueued() {
        while (true) {
            val item = queue.poll() as? DisposableTask ?: break
            item.discard()
            dropped.incrementAndGet()
        }
    }
}

/** Shared by AR guidance and clean Camera2 preview; inference can be attached in the next stage. */
internal object VisualAnalysisRuntime {
    data class Hint(val cameraId: String, val text: String?, val atNs: Long)
    val scopes = kotlinx.coroutines.flow.MutableStateFlow<Scope?>(null)
    val observation = kotlinx.coroutines.flow.MutableStateFlow<Observation?>(null)
    @Volatile var epoch = ""
    @Volatile var faceProbe: ((CameraAnalysisFrame)->Unit)?=null
    val hint = kotlinx.coroutines.flow.MutableStateFlow<Hint?>(null)
    private val pipelineCounter = AtomicLong()
    val pipeline = LatestFrameAnalysisPipeline<CameraAnalysisFrame>({ it }) { frame, _ ->
        frame.camera?.cameraId?.let { id ->
            val start = System.nanoTime()
            val meta = frame.captureMetadata
            val camera=frame.camera
            if (frame.epoch.isEmpty() && camera?.previewWidth!=null && camera.previewHeight!=null && frame.image!=null) {
                val face=if(meta?.faceX!=null && meta.faceY!=null) Mark(meta.faceX,meta.faceY) else null
                scopes.value=scope(id,start,frame.image,camera.previewWidth.toFloat()/camera.previewHeight,frame.rotationDegrees ?: 0,frame.mirrored,face,meta?.afState)
            }
            val exposure = meta?.exposureTimeNs?.let { duration -> meta.iso?.let { it.toDouble()*duration } }?.takeIf { it>0 }
            val appearance = frame.image?.let { measure(it,frame.rotationDegrees ?: 0) }
            observation.value = appearance?.let {
                Observation(it,frame.pose?.takeIf { p -> p.trackingState == com.framelock.core.model.TrackingState.TRACKING }?.guide(),
                    id,start,exposure,frame.epoch,meta?.whiteBalance,meta?.afState,frame.timestampNs,
                    frame.image?.let { image -> lightGrid(image,frame.rotationDegrees ?: 0) }.orEmpty())
            }
            if (pipelineCounter.incrementAndGet()%30L==0L) com.framelock.app.capture.CameraDiagnostics.record("Appearance analysis ${(System.nanoTime()-start)/1000} µs")
            hint.value = Hint(id, frameAdvisory(frame), System.nanoTime())
            faceProbe?.invoke(frame)
        }
    }
}
