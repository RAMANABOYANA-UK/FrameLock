@file:Suppress("DEPRECATION")

package com.framelock.app.capture

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.io.File

/** A single camera queue serializes capture, interruption and resource teardown. */
internal object CaptureQueue {
    val worker by lazy { Handler(HandlerThread("Clean capture").apply { start() }.looper) }
    @Volatile var busy = false
        private set

    // Reserve before posting open, so an immediate Back tap cannot resume AR in the gap.
    fun acquire() {
        check(!busy) { "Camera still closing. Retry shortly." }
        busy = true
    }

    fun release() { busy = false }
}

internal class CaptureEngine(
    private val context: Context,
    private val mode: Mode,
    private val update: (Stage, CameraPlan?, String?, File?) -> Unit
) {
    private val handler = CaptureQueue.worker
    private val state = CaptureState()
    private var camera: CameraDevice? = null
    private var openRequested = false
    @Volatile private var cancelled = false
    private var stream: CameraCaptureSession? = null
    private var preview: Surface? = null
    private var jpeg: ImageReader? = null
    private var recorder: MediaRecorder? = null
    private var video: Surface? = null
    private var plan: CameraPlan? = null
    private val media = LocalMedia(context, mode)
    private val timeout = Runnable { fail("Camera did not respond. Retry or select a smaller format.") }

    private fun guarded(block: () -> Unit) {
        if (state.stage == Stage.CLOSED) return
        try {
            block()
        } catch (e: Exception) {
            Log.e("FrameLock", "Capture failed at ${state.stage}", e)
            fail(e.message ?: "Camera unavailable. Try a smaller format.")
        }
    }

    @SuppressLint("MissingPermission")
    fun open(texture: SurfaceTexture, display: Int, option: Int) {
        CaptureQueue.acquire()
        handler.post {
            guarded {
                if (cancelled) return@guarded finish()
                val manager = checkNotNull(context.getSystemService(CameraManager::class.java))
                val config = manager.plan(mode, display, option)
                plan = config
                texture.setDefaultBufferSize(config.preview.width, config.preview.height)
                preview = Surface(texture)
                update(Stage.OPENING, plan, null, null)
                manager.openCamera(config.id, deviceEvents, handler)
                openRequested = true
                handler.postDelayed(timeout, 10000)
            }
        }
    }

    private val deviceEvents = object : CameraDevice.StateCallback() {
        override fun onOpened(device: CameraDevice) {
            if (state.stage == Stage.CLOSED) return device.close()
            camera = device
            guarded {
                if (cancelled) return@guarded finish()
                val config = checkNotNull(plan)
                val outputs = mutableListOf(checkNotNull(preview))
                if (mode == Mode.PHOTO) {
                    val reader = ImageReader.newInstance(config.output.width, config.output.height, ImageFormat.JPEG, 2)
                    jpeg = reader
                    reader.setOnImageAvailableListener(::savePhoto, handler)
                    outputs.add(reader.surface)
                }
                configure(outputs, recording = false)
            }
        }

        override fun onDisconnected(device: CameraDevice) {
            device.close()
            fail("Camera disconnected. Check Review for any finalized clip.")
        }

        override fun onError(device: CameraDevice, error: Int) {
            device.close()
            fail("Camera error $error. Close other camera apps and retry.")
        }

        override fun onClosed(device: CameraDevice) = CaptureQueue.release()
    }

    private fun configure(outputs: List<Surface>, recording: Boolean) {
        val device = checkNotNull(camera)
        device.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (state.stage == Stage.CLOSED) return session.close()
                stream = session
                guarded {
                    if (cancelled) return@guarded finish()
                    val template = if (recording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                    val request = device.createCaptureRequest(template).apply {
                        addTarget(checkNotNull(preview))
                        if (recording) {
                            addTarget(checkNotNull(video))
                            plan?.fpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                        }
                    }
                    session.setRepeatingRequest(request.build(), null, handler)
                    if (recording) checkNotNull(recorder).start()
                    handler.removeCallbacks(timeout)
                    check(state.transition(if (recording) Stage.RECORDING else Stage.READY))
                    update(state.stage, plan, null, null)
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                session.close()
                fail("Unsupported camera stream combination. Try a smaller format.")
            }
        }, handler)
    }

    fun shutter(audio: Boolean) {
        handler.post {
            guarded {
                if (cancelled || state.stage != Stage.READY) return@guarded
                check(media.available > RESERVE_BYTES) { "Free up storage before capturing." }
                handler.postDelayed(timeout, 10000)
                if (mode == Mode.PHOTO) {
                    check(state.transition(Stage.SAVING))
                    val request = checkNotNull(camera).createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    request.addTarget(checkNotNull(jpeg).surface)
                    request.set(CaptureRequest.JPEG_ORIENTATION, checkNotNull(plan).rotation)
                    checkNotNull(stream).capture(request.build(), null, handler)
                } else {
                    check(state.transition(Stage.STARTING))
                    startVideo(checkNotNull(plan), audio)
                }
            }
        }
    }

    private fun savePhoto(reader: ImageReader) = guarded {
        reader.acquireNextImage()?.use { image ->
            if (state.stage != Stage.SAVING) return@use
            val bytes = image.planes[0].buffer
            check(media.available > RESERVE_BYTES + bytes.remaining()) { "Insufficient photo storage" }
            media.pending.outputStream().channel.use { channel ->
                while (bytes.hasRemaining()) channel.write(bytes)
                channel.force(true)
            }
        } ?: return@guarded
        finish(saved = media.finish())
    }

    private fun startVideo(config: CameraPlan, audio: Boolean) {
        val format = config.output
        val budget = recordingBudget(media.available, format.bitrate)
        check(budget > 0) { "Free up storage before recording." }
        val encoder = MediaRecorder()
        recorder = encoder
        encoder.apply {
            if (audio) setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setVideoSize(format.width, format.height)
            setVideoFrameRate(format.fps)
            setVideoEncodingBitRate(format.bitrate)
            if (audio) {
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
            }
            setOrientationHint(config.rotation)
            setMaxFileSize(budget)
            setOutputFile(media.pending)
            setOnErrorListener { _, code, _ -> fail("Recorder error $code. Check available storage and microphone access.") }
            setOnInfoListener { _, code, _ ->
                if (code == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                    finish("Storage limit reached")
                }
            }
            prepare()
        }
        video = encoder.surface
        configure(listOf(checkNotNull(preview), checkNotNull(video)), recording = true)
    }

    fun stop() {
        handler.post { if (state.stage == Stage.RECORDING) finish() }
    }

    fun close() {
        cancelled = true
        handler.post { finish("Capture interrupted") }
    }

    private fun fail(message: String) = finish(message)

    private fun finish(message: String? = null, saved: File? = null) {
        if (state.stage == Stage.CLOSED) return
        val recording = state.stage == Stage.RECORDING
        if (recording) state.transition(Stage.SAVING)
        state.transition(Stage.CLOSED)
        handler.removeCallbacks(timeout)
        runCatching { stream?.stopRepeating() }
        val stopped = recording && runCatching { checkNotNull(recorder).stop() }.isSuccess
        runCatching { stream?.close() }
        runCatching { camera?.close() }
        if (!openRequested) CaptureQueue.release()
        runCatching { jpeg?.close() }
        runCatching { recorder?.release() }
        video?.release()
        preview?.release()
        val file = saved ?: if (stopped) runCatching { media.finish() }.getOrNull() else null
        // Remove only this encoder's unpublished scratch file. Completed media is immutable.
        if (file == null && media.pending.exists()) media.pending.delete()
        val notice = if (recording && file == null) "Video could not be finalized. Check storage or try a longer clip." else message
        update(Stage.CLOSED, plan, notice, file)
    }
}
