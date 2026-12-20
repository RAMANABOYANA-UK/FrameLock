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
import com.framelock.app.vision.VisualAnalysisRuntime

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
    private val preferredId: String? = null,
    private val profile: Profile? = null,
    private val analysisEnabled: () -> Boolean = { true },
    private val update: (Stage, CameraPlan?, String?, File?) -> Unit
) {
    private val handler = CaptureQueue.worker
    private val state = CaptureState()
    private var characteristics: CameraCharacteristics? = null
    private var controlsEnabled = true
    private var configuredAt = 0L
    private var openedAt = 0L
    private var priorFrame = 0L
    private var frameCount = 0
    private var verified = false
    @Volatile var feedback = "Waiting for capture results"
        private set

    private val zoomState=androidx.compose.runtime.mutableFloatStateOf(1f)
    val reportedZoom get()=zoomState.floatValue
    private var zoomRatio=1f
    private var updateZoom:((Float)->Unit)?=null
    fun zoom(value:Float) {
        handler.post { if(!cancelled) updateZoom?.invoke(value) }
    }
    private fun configureIntent(builder: CaptureRequest.Builder) {
        if(android.os.Build.VERSION.SDK_INT>=30 && zoomRatio!=1f)
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO,zoomRatio)
        val intent = profile ?: return
        val info = characteristics ?: return
        if (!controlsEnabled) return
        val af = if (mode == Mode.VIDEO) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
        if (info[CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES]?.contains(af) == true)
            builder.set(CaptureRequest.CONTROL_AF_MODE,af)
        if (mode == Mode.VIDEO && intent.motion &&
            info[CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.contains(1) == true)
            builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,1)
        val range = info[CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE]
        val observation = VisualAnalysisRuntime.observation.value?.takeIf {
            it.camera == plan?.id && System.nanoTime()-it.time in 0..800_000_000L
        }?.image
        compensation(intent,info[CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP]?.toDouble(),
            range?.let { it.lower..it.upper },observation?.highlights,observation?.center)?.let {
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION,it)
        }
    }

    private fun result(request: CaptureRequest, result: TotalCaptureResult) {
        val timestamp = result[CaptureResult.SENSOR_TIMESTAMP] ?: return
        if (priorFrame == 0L) priorFrame = timestamp
        if (++frameCount >= 61 && timestamp > priorFrame) {
            CameraDiagnostics.record("${state.stage} camera cadence ${60_000_000_000L/(timestamp-priorFrame)} fps · thermal ${DeviceCapabilityEngine.thermal(context)} · heap ${Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory()}")
            priorFrame = timestamp
            frameCount = 1
        }
        if (verified || profile == null || !controlsEnabled) return
        val actual = listOfNotNull(
            request[CaptureRequest.CONTROL_AF_MODE]?.let { it == result[CaptureResult.CONTROL_AF_MODE] },
            request[CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION]?.let { it == result[CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION] },
            request[CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE]?.let { it == result[CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE] }
        )
        verified = controlsEnabled && actual.isNotEmpty() && actual.all { it }
        feedback = if (verified) "Camera confirmed sampled controls" else "Automatic fallback · settings unverified"
        if (verified) CameraDiagnostics.record("Reported AE=${result[CaptureResult.CONTROL_AE_TARGET_FPS_RANGE]} $feedback after ${(System.nanoTime()-configuredAt)/1000000} ms")
    }

    private var camera: CameraDevice? = null
    private var openRequested = false
    @Volatile private var cancelled = false
    private var stream: CameraCaptureSession? = null
    private var preview: Surface? = null
    private var jpeg: ImageReader? = null
    private var analysisReader: ImageReader? = null
    private var analysisImageThread: HandlerThread? = null
    private var analysisImageHandler: Handler? = null
    private val analysisSource by lazy { Camera2AnalysisSource(VisualAnalysisRuntime.pipeline) }
    private var recorder: MediaRecorder? = null
    private var video: Surface? = null
    private var plan: CameraPlan? = null
    private var requestedAudio = false
    private var intendedAudio = false
    private var configurationGeneration = 0L
    @Volatile var recordingNotice: String? = null
        private set
    @Volatile var analysisAvailable = false
        private set
    private var currentOption = 0
    private var displayRotation = 0
    private var attempts = 0
    private var recovering = false
    private val media = LocalMedia(context, mode)
    private val timeout = Runnable { if (state.stage == Stage.STARTING) recoverVideo() else fail("Camera did not respond. Retry or select a smaller format.") }

    private fun guarded(block: () -> Unit) {
        if (state.stage == Stage.CLOSED) return
        try {
            block()
        } catch (e: Exception) {
            Log.e("FrameLock", "Capture failed at ${state.stage}", e)
            CameraDiagnostics.record("Failure at ${state.stage}: ${e.javaClass.simpleName}: ${e.message}")
            if (state.stage == Stage.STARTING) recoverVideo() else fail(e.message ?: "Camera unavailable. Try a smaller format.")
        }
    }

    @SuppressLint("MissingPermission")
    fun open(texture: SurfaceTexture, display: Int, option: Int) {
        openedAt = System.nanoTime()
        CaptureQueue.acquire()
        handler.post {
            guarded {
                if (cancelled) return@guarded finish()
                val manager = checkNotNull(context.getSystemService(CameraManager::class.java))
                currentOption = option
                displayRotation = display
                val config = manager.plan(mode, display, option, preferredId, profile)
                characteristics = manager.getCameraCharacteristics(config.id)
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
                config.analysis?.let { size ->
                    val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
                    analysisReader = reader
                    val analysisHandler = analysisImageHandler()
                    reader.setOnImageAvailableListener({ source ->
                        runCatching {
                            val interval = com.framelock.app.vision.thermalInterval(DeviceCapabilityEngine.thermal(context))
                            if (analysisEnabled() && interval != Long.MAX_VALUE) analysisSource.onImage(source, config, interval * 1_000_000L)
                            else analysisSource.discard(source)
                        }.onFailure { Log.w("FrameLock", "Analysis image skipped", it) }
                    }, analysisHandler)
                }
                configure(recording = false)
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

        override fun onClosed(device: CameraDevice) {
            if (openRequested) {
                openRequested = false
                CaptureQueue.release()
            }
        }
    }

    private fun configure(recording: Boolean, includeAnalysis: Boolean = analysisReader != null) {
        val generation = ++configurationGeneration
        val device = checkNotNull(camera)
        val outputs = com.framelock.app.vision.cleanOutputs(checkNotNull(preview),video,jpeg?.surface,
            analysisReader?.surface?.takeIf { includeAnalysis },recording)
        device.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (state.stage == Stage.CLOSED || generation != configurationGeneration || cancelled) return session.close()
                stream = session
                guarded {
                    if (cancelled) return@guarded finish()
                    val template = if (recording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                    val request = device.createCaptureRequest(template).apply {
                        addTarget(checkNotNull(preview))
                        if (includeAnalysis) analysisReader?.surface?.let(::addTarget)
                        if (recording) {
                            addTarget(checkNotNull(video))
                            plan?.fpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                        }
                    }
                    configuredAt = System.nanoTime()
                    priorFrame = 0
                    frameCount = 0
                    verified = false
                    feedback = "Waiting for capture results"
                    val original = request.build()
                    val callback = object : CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureCompleted(
                            session: CameraCaptureSession,
                            request: CaptureRequest,
                            result: TotalCaptureResult
                        ) {
                            if (generation != configurationGeneration || cancelled) return
                            if(android.os.Build.VERSION.SDK_INT>=30)
                                result[CaptureResult.CONTROL_ZOOM_RATIO]?.let { zoomState.floatValue=it }
                            analysisSource.onCaptureResult(result,plan)
                            result(request,result)
                        }
                    }
                    try {
                        if (includeAnalysis && controlsEnabled && profile!=null &&
                            characteristics?.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES)?.contains(1)==true)
                            request.set(CaptureRequest.STATISTICS_FACE_DETECT_MODE,1)
                        configureIntent(request)
                        session.setRepeatingRequest(request.build(),callback,handler)
                    } catch (error: Exception) {
                        if (profile == null || !controlsEnabled) throw error
                        controlsEnabled = false
                        feedback = "Automatic fallback · settings unverified"
                        session.setRepeatingRequest(original,callback,handler)
                    }
                    CameraDiagnostics.record("Configured camera=${plan?.id} preview=${plan?.preview} requested=${plan?.output} AE=${plan?.fpsRange} YUV=${if(includeAnalysis) plan?.analysis else null} analysis=$includeAnalysis startup ${(System.nanoTime()-openedAt)/1000000} ms")
                    analysisAvailable = includeAnalysis && analysisReader != null
                    if (recording) {
                        checkNotNull(recorder).start()
                        recordingNotice = captureNotice(intendedAudio, requestedAudio, analysisAvailable)
                    }
                    handler.removeCallbacks(timeout)
                    check(state.transition(if (recording) Stage.RECORDING else Stage.READY))
                    CameraDiagnostics.record("Session ${state.stage} preview=${preview?.isValid} recording=${video?.isValid}")
                    update(state.stage, plan, if (!recording && plan?.output?.fps == 0 && mode == Mode.VIDEO) "Video unavailable with detected settings. Switch to Photo." else if (!recording && attempts > 0) "Video could not start. Preview restored; try a smaller quality or Photo." else if (recording && !requestedAudio) "Silent recording" else null, null)
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                session.close()
                if (state.stage == Stage.CLOSED || generation != configurationGeneration || cancelled) return
                if (includeAnalysis && analysisReader != null) {
                    Log.i("FrameLock", "Camera analysis stream unsupported; continuing without analysis")
                    closeAnalysisReader()
                    configure(recording, includeAnalysis = false)
                } else {
                    if (recording) recoverVideo() else fail("Camera preview could not start. Try a smaller quality or close other camera apps.")
                }
            }
        }, handler)
    }

    fun shutter(audio: Boolean) {
        handler.post {
            guarded {
                if (cancelled || state.stage != Stage.READY) return@guarded
                if (!state.canCapture(mode, checkNotNull(plan).output.fps)) {
                    update(Stage.READY, plan, "No supported video setting was found. Switch to Photo or try another device.", null)
                    return@guarded
                }
                check(media.available > RESERVE_BYTES) { "Free up storage before capturing." }
                handler.postDelayed(timeout, 10000)
                if (mode == Mode.PHOTO) {
                    check(state.transition(Stage.SAVING))
                    val request = checkNotNull(camera).createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                    val info=checkNotNull(characteristics)
                    request.set(CaptureRequest.JPEG_QUALITY,95.toByte())
                    fun setQuality(key:CaptureRequest.Key<Int>,available:IntArray?,wanted:Int,label:String) {
                        val selected=stillProcessingMode(available,wanted)
                        if(selected!=null) request.set(key,selected)
                        CameraDiagnostics.record("Still $label=${selected ?: "unsupported"}")
                    }
                    setQuality(CaptureRequest.NOISE_REDUCTION_MODE,info[CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES],CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY,"NR")
                    setQuality(CaptureRequest.EDGE_MODE,info[CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES],CaptureRequest.EDGE_MODE_HIGH_QUALITY,"edge")
                    setQuality(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE,info[CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES],CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY,"aberration")
                    setQuality(CaptureRequest.HOT_PIXEL_MODE,info[CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES],CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY,"hotPixel")
                    request.set(CaptureRequest.CONTROL_AE_MODE,CaptureRequest.CONTROL_AE_MODE_ON)
                    request.set(CaptureRequest.CONTROL_AWB_MODE,CaptureRequest.CONTROL_AWB_MODE_AUTO)
                    request.addTarget(checkNotNull(jpeg).surface)
                    configureIntent(request)
                    request.set(CaptureRequest.JPEG_ORIENTATION, checkNotNull(plan).rotation)
                    val expectedNr=request[CaptureRequest.NOISE_REDUCTION_MODE]
                    val expectedEdge=request[CaptureRequest.EDGE_MODE]
                    checkNotNull(stream).capture(request.build(),object:CameraCaptureSession.CaptureCallback() {
                        override fun onCaptureCompleted(session:CameraCaptureSession,request:CaptureRequest,result:TotalCaptureResult) {
                            CameraDiagnostics.record("Still selected NR=$expectedNr actual=${result[CaptureResult.NOISE_REDUCTION_MODE]} EDGE=$expectedEdge actual=${result[CaptureResult.EDGE_MODE]}")
                        }
                    },handler)
                } else {
                    check(state.transition(Stage.STARTING))
                    intendedAudio = audio
                    requestedAudio = audio
                    recordingNotice = null
                    attempts = 0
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

    private fun recoverVideo() {
        if (cancelled || state.stage != Stage.STARTING || recovering) return
        recovering = true
        configurationGeneration++
        try {
            handler.removeCallbacks(timeout)
            runCatching { stream?.close() }
            stream = null
            runCatching { recorder?.release() }
            recorder = null
            video?.release()
            video = null
            CameraDiagnostics.record("Recording candidate rejected: ${plan?.output}; audio=$requestedAudio")
            if (attempts++ < 5) {
                if (profile != null && controlsEnabled) controlsEnabled = false
                else if (requestedAudio) requestedAudio = false
                else {
                    val manager = checkNotNull(context.getSystemService(CameraManager::class.java))
                    val next = runCatching { manager.plan(mode, displayRotation, ++currentOption, preferredId, profile) }.getOrNull()?.takeIf { it.output.fps > 0 }
                    if (next == null) {
                        configure(false, false)
                        return
                    }
                    plan = next.copy(preview = checkNotNull(plan).preview)
                }
                handler.post {
                    guarded {
                        if (!cancelled && state.stage == Stage.STARTING) {
                            handler.postDelayed(timeout, 10000)
                            startVideo(checkNotNull(plan), requestedAudio)
                        }
                    }
                }
            } else configure(false, false)
        } finally { recovering = false }
    }

    private fun startVideo(config: CameraPlan, audio: Boolean) {
        CameraDiagnostics.record("Preparing AVC ${config.output}, audio=$audio")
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
            setOnErrorListener { source, code, _ ->
                handler.post { if (recorder === source && !cancelled) fail("Recorder error $code. Check available storage and microphone access.") }
            }
            setOnInfoListener { source, code, _ ->
                handler.post {
                    if (recorder === source && code == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) finish("Storage limit reached")
                }
            }
            prepare()
        }
        video = encoder.surface
        configure(recording = true)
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
        configurationGeneration++
        handler.removeCallbacks(timeout)
        runCatching { stream?.stopRepeating() }
        val stopped = recording && runCatching { checkNotNull(recorder).stop() }.isSuccess
        runCatching { stream?.close() }
        runCatching { camera?.close() }
        runCatching { jpeg?.close() }
        closeAnalysisReader()
        runCatching { recorder?.release() }
        video?.release()
        preview?.release()
        val file = saved ?: if (stopped) runCatching { media.finish() }.getOrNull() else null
        // Remove only this encoder's unpublished scratch file. Completed media is immutable.
        if (file == null && media.pending.exists()) media.pending.delete()
        if (!openRequested) CaptureQueue.release()
        val notice = if (recording && file == null) "Video could not be finalized. Check storage or try a longer clip." else message
        update(Stage.CLOSED, plan, notice, file)
    }

    private fun closeAnalysisReader() {
        analysisReader?.setOnImageAvailableListener(null, null)
        runCatching { analysisReader?.close() }
        analysisReader = null
        analysisImageThread?.quitSafely()
        analysisImageThread = null
        analysisImageHandler = null
    }

    private fun analysisImageHandler(): Handler {
        analysisImageHandler?.let { return it }
        val thread = HandlerThread("FrameLock analysis images").apply { start() }
        analysisImageThread = thread
        return Handler(thread.looper).also { analysisImageHandler = it }
    }
}
