package com.framelock.app.capture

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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.util.Locale
import com.framelock.app.memory.RecreatePanel
import com.framelock.app.memory.ReferenceInput
import com.framelock.app.*
import com.framelock.app.vision.VisualAnalysisRuntime

internal fun ComponentActivity.cameraRoot() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setBackgroundColor(com.framelock.app.FrameLockStyle.background)
    com.framelock.app.FrameLockStyle.init(this@cameraRoot)
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
    setContentView(this)
}

internal fun LinearLayout.control(title: String, click: () -> Unit) = Button(context).apply {
    isAllCaps = false
    text = title
    textSize = 14f
    setTextColor(com.framelock.app.FrameLockStyle.white)
    background = com.framelock.app.FrameLockStyle.rounded(com.framelock.app.FrameLockStyle.raised, 14f)
    minHeight = (48 * resources.displayMetrics.density).toInt()
    setPadding((8 * resources.displayMetrics.density).toInt(), 0, (8 * resources.displayMetrics.density).toInt(), 0)
    setOnClickListener { click() }
    this@control.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
        val margin = (4 * resources.displayMetrics.density).toInt()
        setMargins(margin, margin, margin, margin)
    })
}

internal fun LinearLayout.studioHeader(title: String, back: () -> Unit) {
    val dp = resources.displayMetrics.density
    addView(LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding((12 * dp).toInt(), (8 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        addView(Button(context).apply {
            text = "‹"
            textSize = 26f
            contentDescription = "Back"
            setTextColor(FrameLockStyle.white)
            background = FrameLockStyle.rounded(FrameLockStyle.raised, 24f)
            setOnClickListener { back() }
        }, LinearLayout.LayoutParams((48 * dp).toInt(), (48 * dp).toInt()))
        addView(styledText(context, title, 23f, FrameLockStyle.white, true).apply {
            setPadding((12 * dp).toInt(), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
    })
}

internal fun LinearLayout.studioPrimary(title: String, click: () -> Unit): Button =
    control(title, click).apply {
        background = FrameLockStyle.rounded(FrameLockStyle.blue, 18f)
        setTextColor(FrameLockStyle.background)
        textSize = 15f
    }

internal fun LinearLayout.studioCard(): LinearLayout {
    val dp = resources.displayMetrics.density
    return LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = FrameLockStyle.rounded(FrameLockStyle.surface, 22f)
        tag = "studio-card"
        val inset = (12 * dp).toInt()
        setPadding(inset, inset, inset, inset)
        this@studioCard.addView(this, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(inset, (6 * dp).toInt(), inset, (6 * dp).toInt())
        })
    }
}
internal fun LinearLayout.caption(title: String) = TextView(context).also {
    it.text = title
    it.gravity = Gravity.CENTER_VERTICAL
    it.textSize = 13f
    it.setTextColor(com.framelock.app.FrameLockStyle.white)
    it.setPadding((14 * resources.displayMetrics.density).toInt(), (10 * resources.displayMetrics.density).toInt(), (14 * resources.displayMetrics.density).toInt(), (10 * resources.displayMetrics.density).toInt())
    if (tag != "studio-card") it.background = FrameLockStyle.rounded(FrameLockStyle.surface, 12f)
    addView(it, LinearLayout.LayoutParams(-1, -2))
}

class CaptureActivity : ComponentActivity(), TextureView.SurfaceTextureListener {
    private lateinit var preview: TextureView
    private lateinit var frame: FrameLayout
    private lateinit var status: TextView
    private lateinit var shutter: Button
    private lateinit var photo: Button
    private lateinit var video: Button
    private lateinit var mic: Button
    private lateinit var smaller: Button
    private lateinit var review: Button
    private lateinit var guide: Button
    private lateinit var memory: RecreatePanel
    private lateinit var captureModes: LinearLayout
    private lateinit var captureActions: LinearLayout
    @Volatile private var recreate = false
    private val coach by lazy { intent.getStringExtra("coachShot")?.let { id -> AssetShotLibrary.load(assets).find { it.id == id }?.let(::recipe) } }
    private val staticCoachShot by lazy { AssetShotLibrary.load(assets).first { it.id == "static" }.defaults }
    private lateinit var coachHint: TextView
    private val motion = java.util.ArrayDeque<com.framelock.core.model.MotionSample>()
    private val gyro by lazy { com.framelock.app.ar.GyroRecorder(this) { sample ->
        motion.addLast(sample)
        while (motion.isNotEmpty() && sample.timestampMs - motion.first.timestampMs > 2000) motion.removeFirst()
    } }
    private var mode = Mode.PHOTO
    private var option = 0
    private var audio = false
    private var foreground = false
    private var engine: CaptureEngine? = null
    private var stage = Stage.CLOSED
    private var plan: CameraPlan? = null
    private var started = 0L
    private var waitingSince = 0L
    private val retryOpen = Runnable { connect() }
    private val tick = object : Runnable {
        override fun run() {
            if (stage != Stage.RECORDING) return
            val seconds = (SystemClock.elapsedRealtime() - started) / 1000
            status.text = String.format(Locale.US, "● REC   %02d:%02d   ·   %s", seconds / 60, seconds % 60,
                if (audio) "Mic requested" else "Silent")
            if (coach?.id == "static") {
                val shot = staticCoachShot
                val result = com.framelock.core.continuity.ShakeRule.evaluate(com.framelock.core.continuity.RuleContext(com.framelock.core.model.SceneSetup(emptyList()), shot, emptyList(), motionSamples = motion.toList()))
                coachHint.text = guidance(listOf(result), coach!!.movement)
            }
            status.postDelayed(this, 250)
        }
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) connect() else unavailable("Camera permission needed. Tap Retry or allow it in Settings.")
    }
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        audio = it
        if (!it) Toast.makeText(this, "Microphone denied. Video will be silent.", Toast.LENGTH_LONG).show()
        controls()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        mode = if ((state?.getBoolean("video") ?: (coach != null))) Mode.VIDEO else Mode.PHOTO
        val root = cameraRoot()
        val nav = LinearLayout(this)
        root.addView(nav)
        guide = nav.control("‹") { finish() }.apply {
            contentDescription = "Back"
            textSize = 24f
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { weight = 0f; width = (48 * resources.displayMetrics.density).toInt() }
        }
        nav.addView(styledText(this, coach?.id?.replace('_', ' ')?.replaceFirstChar(Char::uppercase) ?: "Camera", 18f, FrameLockStyle.white, true), LinearLayout.LayoutParams(0, -2, 1.3f))
        review = nav.control("Gallery") { openLibrary(null) }
        nav.control("Memory") {
            if (stage == Stage.READY && !recreate) {
                recreate = true
                captureModes.visibility = View.GONE
                captureActions.visibility = View.GONE
                memory.show()
            }
        }
        frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        preview = TextureView(this).apply { surfaceTextureListener = this@CaptureActivity }
        frame.addView(preview)
        coachHint = TextView(this).apply {
            text = coach?.prepare.orEmpty()
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding((16 * resources.displayMetrics.density).toInt(), (13 * resources.displayMetrics.density).toInt(), (16 * resources.displayMetrics.density).toInt(), (13 * resources.displayMetrics.density).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xdd0c1012.toInt())
                setStroke(resources.displayMetrics.density.toInt().coerceAtLeast(1), 0x40ffffff)
                cornerRadius = 18f * resources.displayMetrics.density
            }
            visibility = if (coach != null) View.VISIBLE else View.GONE
            contentDescription = text
        }
        frame.addView(coachHint, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            val margin = (12 * resources.displayMetrics.density).toInt()
            setMargins(margin, margin, margin, margin)
        })
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitPreview() }
        status = root.caption("Getting your camera ready").apply { setTextColor(FrameLockStyle.muted) }
        val modes = LinearLayout(this)
        captureModes = modes
        root.addView(modes)
        photo = modes.control("Photo") { select(Mode.PHOTO) }
        video = modes.control("Video") { select(Mode.VIDEO) }
        mic = modes.control("Mic off") {
            if (audio) audio = false
            else if (granted(Manifest.permission.RECORD_AUDIO)) audio = true
            else microphone.launch(Manifest.permission.RECORD_AUDIO)
            controls()
        }
        val actions = LinearLayout(this)
        captureActions = actions
        root.addView(actions)
        shutter = actions.studioPrimary("Open camera") { trigger() }.apply {
            textSize = 18f
            minimumHeight = (72 * resources.displayMetrics.density).toInt()
        }
        smaller = actions.control("Quality") { option++; restart() }.apply {
            layoutParams = (layoutParams as LinearLayout.LayoutParams).apply { weight = .55f }
        }
        memory = RecreatePanel(this, ::exitRecreate, {
            if (stage == Stage.READY) {
                trigger()
            }
        })
        frame.addView(memory.ghost)
        root.addView(memory.panel)
        controls()
    }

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
        status.removeCallbacks(tick)
        engine?.close()
        engine = null
        stage = Stage.CLOSED
    }

    private fun connect() {
        if (!foreground || engine != null || !preview.isAvailable) return
        if (!granted(Manifest.permission.CAMERA)) return unavailable("Camera permission required")
        if (!granted(Manifest.permission.RECORD_AUDIO)) audio = false
        val texture = preview.surfaceTexture ?: return
        stage = Stage.OPENING
        status.text = "Getting your camera ready…"
        controls()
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
        current = CaptureEngine(applicationContext, mode, analysisEnabled = { !recreate }) { next, config, error, file ->
            runOnUiThread {
                if (engine === current && foreground) {
                    stage = next
                    plan = config
                    fitPreview()
                    if (next == Stage.CLOSED) {
                        engine = null
                        if (file != null) openLibrary(file) else unavailable(error ?: "Capture unavailable")
                    } else if (next == Stage.READY && config != null) {
                        coachHint.text = coach?.let { "Ready when you are. " + it.movement }.orEmpty()
                        val f = config.output
                        if (intent.getBooleanExtra("recreate", false)) { intent.removeExtra("recreate"); recreate = true; captureModes.visibility = View.GONE; captureActions.visibility = View.GONE; memory.show() }
                        status.text = error ?: if (experience() != Experience.PRO) "Ready when you are" else "${f.width} × ${f.height}" +
                            if (mode == Mode.VIDEO) "   ·   ${f.fps} fps target" else "   ·   JPEG"
                    } else if (next == Stage.RECORDING) {
                        started = SystemClock.elapsedRealtime()
                        motion.clear()
                        if (coach?.id == "static") { gyro.setActive(true); gyro.align(started, SystemClock.elapsedRealtimeNanos()) }
                        coachHint.text = coach?.movement.orEmpty()
                        coachHint.contentDescription = coachHint.text
                        tick.run()
                    }
                    controls()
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
        status.text = reason
        controls()
    }

    private fun trigger() {
        if (recreate) exitRecreate()
        when (stage) {
            Stage.CLOSED -> if (granted(Manifest.permission.CAMERA)) connect() else permission.launch(Manifest.permission.CAMERA)
            Stage.READY -> {
                stage = if (mode == Mode.PHOTO) Stage.SAVING else Stage.STARTING
                status.text = if (mode == Mode.PHOTO) "Saving photo…" else "Starting video…"
                engine?.shutter(audio)
            }
            Stage.RECORDING -> {
                stage = Stage.SAVING
                status.text = "Finalizing video…"
                engine?.stop()
            }
            else -> return
        }
        controls()
    }

    private fun controls() {
        val idle = stage == Stage.CLOSED || stage == Stage.READY
        listOf(photo, video, mic, smaller, review, guide).forEach {
            it.isEnabled = idle
            it.alpha = if (idle) 1f else 0.45f
        }
        val blue = com.framelock.app.FrameLockStyle.blue
        val dark = com.framelock.app.FrameLockStyle.raised
        photo.background = com.framelock.app.FrameLockStyle.rounded(if (mode == Mode.PHOTO) blue else dark, 14f)
        video.background = com.framelock.app.FrameLockStyle.rounded(if (mode == Mode.VIDEO) blue else dark, 14f)
        photo.setTextColor(if (mode == Mode.PHOTO) FrameLockStyle.background else FrameLockStyle.white)
        video.setTextColor(if (mode == Mode.VIDEO) FrameLockStyle.background else FrameLockStyle.white)
        shutter.setTextColor(FrameLockStyle.background)
        mic.visibility = if (mode == Mode.VIDEO) View.VISIBLE else View.GONE
        mic.text = if (audio) "Mic on" else "Mic off"
        smaller.visibility = if (idle && plan?.hasSmaller == true) View.VISIBLE else View.GONE
        shutter.isEnabled = (idle && !(stage == Stage.READY && mode == Mode.VIDEO && plan?.output?.fps == 0)) || stage == Stage.RECORDING
        shutter.background = com.framelock.app.FrameLockStyle.rounded(if (stage == Stage.RECORDING) 0xffff8074.toInt() else blue, 18f)
        shutter.text = when (stage) {
            Stage.CLOSED -> "Retry"
            Stage.READY -> if (mode == Mode.PHOTO) "Take photo" else "Record video"
            Stage.RECORDING -> "■  Stop"
            else -> "Please wait…"
        }
    }

    private fun openLibrary(file: File?) {
        disconnect()
        if (file != null && file.extension == "mp4" && intent.getBooleanExtra("projectCapture", false)) {
            setResult(RESULT_OK, android.content.Intent().putExtra("take", file.name))
            finish()
        } else startActivity(MediaReviewActivity.intent(this, file))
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
        captureModes.visibility = View.VISIBLE
        captureActions.visibility = View.VISIBLE
    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        disconnect()
        CaptureQueue.worker.post { texture.release() }
        return false
    }
}



