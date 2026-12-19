package com.framelock.app.capture

import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.ui.*
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.SystemClock
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.Locale
import com.framelock.app.memory.RecreatePanel
import com.framelock.app.memory.ReferenceInput
import com.framelock.app.*
import com.framelock.app.vision.VisualAnalysisRuntime

class CaptureActivity : ComponentActivity(), TextureView.SurfaceTextureListener {
    private lateinit var preview: TextureView
    private lateinit var frame: FrameLayout
    private var recordingNotice by mutableStateOf<String?>(null)
    private var analysisAvailable by mutableStateOf(false)
    private val framingCue by lazy { intent.getStringExtra("framingCue") }
    private var status by mutableStateOf("Getting your camera ready")
    private lateinit var memory: RecreatePanel
    @Volatile private var recreate = false
    private var comparisonId: String? = null
    private var memoryVisible by mutableStateOf(false)
    private val coach by lazy { intent.getStringExtra("coachShot")?.let { id -> AssetShotLibrary.load(assets).find { it.id == id }?.let(::recipe) } }
    private val staticCoachShot by lazy { AssetShotLibrary.load(assets).first { it.id == "static" }.defaults }
    private var coachHint by mutableStateOf("")
    private val motion = java.util.ArrayDeque<com.framelock.core.model.MotionSample>()
    private val gyro by lazy { com.framelock.app.ar.GyroRecorder(this) { sample ->
        motion.addLast(sample)
        while (motion.isNotEmpty() && sample.timestampMs - motion.first.timestampMs > 2000) motion.removeFirst()
    } }
    private var mode by mutableStateOf(Mode.PHOTO)
    private var preferredId: String? = null
    private var optionsVisible by mutableStateOf(false)
    private var option = 0
    private var permissionAttempted = false
    private var guides by mutableStateOf(false)
    private var explainGuides by mutableStateOf(false)
    private var audio by mutableStateOf(false)
    private var foreground = false
    private var engine: CaptureEngine? = null
    private var stage by mutableStateOf(Stage.CLOSED)
    private var plan by mutableStateOf<CameraPlan?>(null)
    private var started = 0L
    private var waitingSince = 0L
    private val retryOpen = Runnable { connect() }
    private val tick = object : Runnable {
        override fun run() {
            if (stage != Stage.RECORDING) return
            val seconds = (SystemClock.elapsedRealtime() - started) / 1000
            status = String.format(Locale.US, "● REC   %02d:%02d   ·   %s", seconds / 60, seconds % 60,
                if (recordingNotice?.contains("Audio unavailable") == true) "Silent" else if (audio) "Mic active" else "Silent")
            if (coach?.id == "static") {
                val shot = staticCoachShot
                val result = com.framelock.core.continuity.ShakeRule.evaluate(com.framelock.core.continuity.RuleContext(com.framelock.core.model.SceneSetup(emptyList()), shot, emptyList(), motionSamples = motion.toList()))
                coachHint = guidance(listOf(result), coach!!.movement)
            }
            preview.postDelayed(this, 250)
        }
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) connect() else unavailable("Camera permission needed. Tap Retry or allow it in Settings.")
    }
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        audio = it
        if (!it) Toast.makeText(this, "Microphone denied. Video will be silent.", Toast.LENGTH_LONG).show()

    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        mode = if ((state?.getBoolean("video") ?: (coach != null || intent.getBooleanExtra("projectCapture", false)))) Mode.VIDEO else Mode.PHOTO
        FrameLockStyle.init(this)
        frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = TextureView(this).apply { surfaceTextureListener = this@CaptureActivity }
        frame.addView(preview)
        frame.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                frame.post { fitPreview() }
            }
        }
        memory = RecreatePanel(this, ::exitRecreate, { if (stage == Stage.READY) trigger() })
        frame.addView(memory.ghost)
        coachHint = coach?.prepare.orEmpty()
        setContent {
            androidx.activity.compose.BackHandler(!idle || memoryVisible) {
                if (stage == Stage.CLOSED) finish() else if (memoryVisible) exitRecreate() else if (stage == Stage.RECORDING) trigger()
            }
            if (optionsVisible) Options()
            if (explainGuides) androidx.compose.ui.window.Dialog({ explainGuides = false }) {
                Pane("Face guides") {
                    Body("With everyone’s permission, follow up to two faces on this phone. Arrows help you frame the shot. Guides stay out of saved photos and videos.")
                    Action("Turn on guides", Glyph.Mark) { guides = true; explainGuides = false }
                    Action("Cancel", primary = false) { explainGuides = false }
                }
            }
            StudioTheme(null, null) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundAction(Glyph.Back, "Back") { if (idle) finish() }
                        Box(Modifier.weight(1f)) { Label(if (memoryVisible) "Frame Memory" else coach?.id?.replace('_', ' ') ?: "Quick camera", Lime) }
                        if (!memoryVisible && (stage == Stage.READY || stage == Stage.RECORDING)) {
                            Box(Modifier.glass(24.dp).clickable {
                                if (guides) guides = false else explainGuides = true
                            }.padding(horizontal = 12.dp, vertical = 14.dp)) {
                                Body(if (guides) "Guides on" else "Face guides", if (guides) Lime else Paper)
                            }
                        }
                        if (idle && !memoryVisible) {
                            RoundAction(Glyph.Reviews, "Gallery") { openLibrary(null) }
                            if (stage == Stage.READY && mode == Mode.PHOTO) RoundAction(Glyph.Mark, "Frame Memory") {
                                recreate = true
                                memoryVisible = true
                                memory.show()
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                        AndroidView({ frame }, Modifier.fillMaxSize())
                        if (guides && !memoryVisible && (stage == Stage.READY || stage == Stage.RECORDING)) FaceGuides(preview)
                        if (!memoryVisible && !guides) Column(Modifier.align(Alignment.TopStart).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            framingCue?.let { Pane("AR framing reference") { Body(it, Paper); Body("Saved reference · Live spatial alignment unavailable") } }
                            if (stage == Stage.RECORDING) recordingNotice?.let { Pane("Recording notice") { Body(it, Coral) } }
                            else if (stage == Stage.READY && !analysisAvailable) Label("Frame analysis unavailable", Muted)
                        }
                        if (!memoryVisible && !guides && framingCue == null && analysisAvailable && (stage == Stage.READY || stage == Stage.RECORDING)) {
                            val evidence by VisualAnalysisRuntime.hint.collectAsState()
                            var advice by remember { mutableStateOf<String?>(null) }
                            LaunchedEffect(evidence, plan?.id) {
                                val sample = evidence
                                advice = sample?.takeIf { it.cameraId == plan?.id && System.nanoTime() - it.atNs in 0L..800_000_000L }?.text
                                kotlinx.coroutines.delay(800)
                                advice = null
                            }
                            advice?.let { message ->
                                Box(Modifier.align(Alignment.TopCenter).padding(12.dp).glass().padding(12.dp)) { Body(message, Paper) }
                            }
                        }
                        Column(Modifier.align(Alignment.BottomCenter).padding(10.dp).glass(18.dp).padding(12.dp)) {
                            Body(status, if (stage == Stage.RECORDING) Coral else Paper)
                            if (coachHint.isNotBlank() && !memoryVisible) Body(coachHint, Paper)
                        }
                    }
                    if (memoryVisible) AndroidView({ memory.panel }, Modifier.fillMaxWidth().height(310.dp))
                    else CameraControls(
                        mode, stage, audio, granted(Manifest.permission.CAMERA), plan?.output?.fps != 0,
                        ::select, ::trigger, { optionsVisible = true }, {
                            if (audio) audio = false
                            else if (granted(Manifest.permission.RECORD_AUDIO)) audio = true
                            else microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun Options() {
        val manager = getSystemService(android.hardware.camera2.CameraManager::class.java)
        val cameras = remember { runCatching {
            manager.cameraIdList.map { id ->
                val info = manager.getCameraCharacteristics(id)
                val facing = when (info[android.hardware.camera2.CameraCharacteristics.LENS_FACING]) {
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK -> "Rear"
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    else -> "External"
                }
                id to "$facing · Camera $id"
            }
        }.getOrDefault(emptyList()) }
        fun choose(id: String?, index: Int) {
            optionsVisible = false
            preferredId = id
            option = index
            restart()
        }
        androidx.compose.ui.window.Dialog({ optionsVisible = false }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Pane("Camera settings") {
                    cameras.forEach { (id, label) ->
                        Action(label, Glyph.Camera, plan?.id == id) { choose(id, 0) }
                    }
                    plan?.let { config ->
                        val f = config.output
                        Body("${f.width} × ${f.height}" + if (mode == Mode.VIDEO) " · ${f.fps} fps target" else " · JPEG")
                        if (config.hasSmaller) Action("Lower resolution", primary = false) { choose(config.id, option + 1) }
                    }
                    Action("Automatic quality", Glyph.Retry, false) { choose(preferredId, 0) }
                    Action("Done") { optionsVisible = false }
                }
            }
        }
    }

    private val idle get() = stage == Stage.CLOSED || stage == Stage.READY
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("video", mode == Mode.VIDEO)
        super.onSaveInstanceState(outState)
    }

    private fun granted(name: String) = checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    private fun select(value: Mode) {
        if (value == mode) return
        mode = value
        option = 0
        restart()
    }

    private fun restart() {
        disconnect()
        plan = null
        connect()
    }

    private fun disconnect() {
        waitingSince = 0L
        gyro.setActive(false)
        motion.clear()
        preview.removeCallbacks(retryOpen)
        preview.removeCallbacks(tick)
        engine?.close()
        engine = null
        stage = Stage.CLOSED
        VisualAnalysisRuntime.hint.value = null
    }

    private fun connect() {
        if (!foreground || engine != null || !preview.isAvailable) return
        if (!granted(Manifest.permission.CAMERA)) return unavailable("Camera permission required")
        if (!granted(Manifest.permission.RECORD_AUDIO)) audio = false
        val texture = preview.surfaceTexture ?: return
        stage = Stage.OPENING
        status = "Getting your camera ready…"

        if (CaptureQueue.busy) {
            val now = SystemClock.elapsedRealtime()
            if (waitingSince == 0L) waitingSince = now
            if (now - waitingSince > 5000) {
                waitingSince = 0L
                return unavailable("Camera is still closing. Retry shortly.")
            }
            preview.removeCallbacks(retryOpen)
            preview.postDelayed(retryOpen, 100)
            return
        }
        waitingSince = 0L
        lateinit var current: CaptureEngine
        current = CaptureEngine(applicationContext, mode, preferredId, analysisEnabled = { !recreate }) { next, config, error, file ->
            runOnUiThread {
                if (engine === current && foreground) {
                    stage = next
                    analysisAvailable = current.analysisAvailable
                    recordingNotice = current.recordingNotice
                    plan = config
                    fitPreview()
                    if (next == Stage.CLOSED) {
                        engine = null
                        if (file != null) openLibrary(file) else unavailable(error ?: "Capture unavailable")
                    } else if (next == Stage.READY && config != null) {
                        coachHint = coach?.let { "Ready when you are. " + it.movement }.orEmpty()
                        val f = config.output
                        if (intent.getBooleanExtra("recreate", false)) { intent.removeExtra("recreate"); recreate = true; memoryVisible = true; memory.show() }
                        status = error ?: if (experience() != Experience.PRO) "Ready when you are" else "${f.width} × ${f.height}" +
                            if (mode == Mode.VIDEO) "   ·   ${f.fps} fps target" else "   ·   JPEG"
                    } else if (next == Stage.RECORDING) {
                        started = SystemClock.elapsedRealtime()
                        recordingNotice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
                        motion.clear()
                        if (coach?.id == "static") { gyro.setActive(true); gyro.align(started, SystemClock.elapsedRealtimeNanos()) }
                        coachHint = coach?.movement.orEmpty()

                        tick.run()
                    }

                } else if (file != null && !isDestroyed) {
                    Toast.makeText(applicationContext, "Interrupted capture saved in Review", Toast.LENGTH_SHORT).show()
                }
            }
        }
        engine = current
        current.open(texture, (preview.display?.rotation ?: 0) * 90, option)
    }

    private fun fitPreview() {
        val p = plan ?: return
        if (frame.width == 0 || frame.height == 0) return
        val ratio = if (p.rotation % 180 == 0) p.preview.width.toDouble() / p.preview.height
            else p.preview.height.toDouble() / p.preview.width
        val width = minOf(frame.width, (frame.height * ratio).toInt())
        val height = (width / ratio).toInt()
        if (preview.layoutParams.width != width || preview.layoutParams.height != height)
            preview.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
        if (::memory.isInitialized) memory.ghost.layoutParams = FrameLayout.LayoutParams(width,height,Gravity.CENTER)
    }

    private fun unavailable(reason: String) {
        stage = Stage.CLOSED
        status = reason
    }

    private fun trigger() {
        comparisonId = if (recreate && mode == Mode.PHOTO) memory.referenceId else null
        if (recreate) exitRecreate()
        when (stage) {
            Stage.CLOSED -> when {
                granted(Manifest.permission.CAMERA) -> connect()
                permissionAttempted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) ->
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$packageName")))
                else -> {
                    permissionAttempted = true
                    permission.launch(Manifest.permission.CAMERA)
                }
            }
            Stage.READY -> {
                stage = if (mode == Mode.PHOTO) Stage.SAVING else Stage.STARTING
                status = if (mode == Mode.PHOTO) "Saving photo…" else "Starting video…"
                engine?.shutter(audio)
            }
            Stage.RECORDING -> {
                stage = Stage.SAVING
                status = "Finalizing video…"
                engine?.stop()
            }
            else -> return
        }

    }

    private fun openLibrary(file: File?) {
        disconnect()
        if (file != null && file.extension == "mp4" && intent.getBooleanExtra("projectCapture", false)) {
            setResult(RESULT_OK, android.content.Intent().putExtra("take", file.name))
            finish()
        } else startActivity(MediaReviewActivity.intent(this, file).putExtra("reference", comparisonId.takeIf { file != null }))
        comparisonId = null
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        VisualAnalysisRuntime.pipeline.start()
        connect()
    }

    override fun onPause() {
        VisualAnalysisRuntime.pipeline.stop()
        exitRecreate()
        foreground = false
        disconnect()
        super.onPause()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) = connect()
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = Unit
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (!recreate || stage != Stage.READY || preview.width == 0 || preview.height == 0) return
        memory.offer {
            val factor = 320.0 / maxOf(preview.width, preview.height)
            val bitmap = preview.getBitmap((preview.width * factor).toInt().coerceAtLeast(1),
                (preview.height * factor).toInt().coerceAtLeast(1)) ?: return@offer null
            val id = plan?.id
            val timestamp = texture.timestamp
            val input: () -> ReferenceInput = { ReferenceInput(bitmap,timestamp,cameraId=id) }
            input
        }
    }
    override fun onDestroy() {
        memory.close()
        super.onDestroy()
    }
    private fun exitRecreate() {
        recreate = false
        memory.hide()
        memoryVisible = false

    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        disconnect()
        CaptureQueue.worker.post { texture.release() }
        return false
    }
}
