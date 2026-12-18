package com.framelock.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.VibrationEffect
import android.os.Vibrator
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.framelock.app.ar.ArSession
import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.ActorPositions
import androidx.lifecycle.lifecycleScope
import com.framelock.app.ar.ArCorePoseSource
import com.framelock.app.ar.PoseSource
import com.framelock.app.ar.ReplayPoseSource
import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.LockResult
import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.app.ar.PreviewRenderer
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.Vec2
import java.util.Locale

class ArActivity : ComponentActivity() {
    private val session = ArSession()
    private val live = ArCorePoseSource()
    private var active: PoseSource? = null
    private var replayButton: Button? = null
    @Volatile private var coordinator = ContinuityCoordinator(ScriptParser())
    private val actors = ActorPlacement { coordinator.setActorSetup(it) }
    private lateinit var actorText: TextView
    private var displayedActors: ActorPositions? = null
    private var nextActorDisplayMs = 0L
    private lateinit var content: FrameLayout
    private lateinit var status: TextView
    private var preview: GLSurfaceView? = null
    private var requested = false
    private var running = false
    private var nextDisplayMs = 0L
    private lateinit var masterButton: Button
    private lateinit var warningLabel: TextView
    private lateinit var miniMap: MiniMapView
    private val border = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT) }
    private var warning: LineWarning? = null
    private var currentPose: CameraPose? = null
    private var testActors = false
    private var cameraReady = false
    private val poseTimeout = Runnable {
        currentPose = null
        status.text = "Waiting for camera pose…"
        updateWarning()
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) status.text = "Camera permission denied. Enable Camera in app settings, then return."
        else if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val count = AssetShotLibrary.load(assets).size
            Log.i("FrameLock", "Shot library entries: $count")
            check(count == 71) { "Expected 71 entries, found $count" }
        } catch (e: Exception) {
            Toast.makeText(this, "Shot library error: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
        }
        content = FrameLayout(this)
        status = TextView(this).apply {
            setBackgroundColor(0xB0000000.toInt())
            setTextColor(android.graphics.Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 14f
            setPadding(32, 32, 32, 32)
            text = "Starting AR…"
        }
        content.foreground = border
        warningLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            textSize = 18f
            setPadding(0, 24, 0, 12)
        }
        val density = resources.displayMetrics.density
        val inset = (10 * density).toInt()
        val mapSize = (minOf(164f, resources.configuration.screenWidthDp * 0.40f) * density).toInt()
        miniMap = MiniMapView(this)
        val telemetry = LinearLayout(this).apply {
            addView(status, LinearLayout.LayoutParams(0, -2, 1f))
            addView(miniMap, LinearLayout.LayoutParams(mapSize, mapSize).apply {
                marginEnd = inset
                topMargin = inset
            })
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(warningLabel)
            addView(telemetry)
        }
        content.addView(header, FrameLayout.LayoutParams(-1, -2))
        setContentView(content)
        addActorControls()
        updateWarning()
    }

    private fun updateWarning() {
        val tracking = currentPose?.trackingState
        masterButton.isEnabled = tracking == TrackingState.TRACKING && coordinator.actorSetup.value != null
        val evaluation = coordinator.liveEvaluation.value
        val next = lineWarning(evaluation?.state, tracking)
        miniMap.update(actors.positions, currentPose, evaluation?.legalSide, next)
        if (warning == next) return
        warning = next
        border.setStroke((6 * resources.displayMetrics.density).toInt(), next.color)
        warningLabel.setBackgroundColor(next.color)
        warningLabel.text = next.label
        if (next == LineWarning.RED) {
            getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createOneShot(160L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun addActorControls() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xB0000000.toInt())
        }
        actorText = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setPadding(24, 12, 24, 8)
            textSize = 15f
        }
        panel.addView(actorText)
        val heights = LinearLayout(this)
        val actions = LinearLayout(this)
        panel.addView(heights)
        masterButton = Button(this).apply {
            text = "Lock from master"
            isAllCaps = false
            setOnClickListener {
                when (coordinator.lockAllFromMaster()) {
                    is LockResult.Locked -> updateWarning()
                    LockResult.TooCloseToLine -> Toast.makeText(
                        this@ArActivity, "Move more than 25 cm from the line.", Toast.LENGTH_SHORT
                    ).show()
                    else -> Toast.makeText(this@ArActivity, "Check actors and tracking.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        panel.addView(masterButton)
        panel.addView(actions)
        content.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        fun heightToggle(actor: String) = ToggleButton(this).apply {
            textOn = "$actor · Standing"
            textOff = "$actor · Sitting"
            isAllCaps = false
            isChecked = true
            heights.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val heightA = heightToggle("A")
        val heightB = heightToggle("B")
        fun action(label: String, click: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
            actions.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        action("Reset") {
            testActors = false
            replayButton?.text = "Replay"
            actors.reset()
            // The coordinator has no clearActorSetup API.
            coordinator = ContinuityCoordinator(ScriptParser())
            switchSource(if (cameraReady) live else null)
            status.text = "Waiting for camera pose…"
            heightA.isChecked = true
            heightB.isChecked = true
            displayActors()
        }
        if (BuildConfig.DEBUG) {
            action("Test actors") {
                testActors = true
                replayButton?.text = "Replay"
                switchSource(null)
                actors.placeTestActors()
                displayActors()
                // Hold the actual master sample until Replay starts, even with a live camera.
                val first = assets.open("table_walk.csv").bufferedReader().use(::parsePoseCsv).first()
                acceptPose(first, "Replay ready · ")
            }
            replayButton = action("Replay") {
                if (active === live || active == null) startReplay() else finishReplay("Replay stopped")
            }
        }
        displayActors()
    }

    private fun displayActors() {
        val positions = actors.positions
        if (positions == displayedActors) return
        displayedActors = positions
        updateWarning()
        fun label(name: String, point: Vec2?) = if (point == null) "Actor $name · not placed"
            else String.format(Locale.US, "Actor %s   x %.2f m   z %.2f m", name, point.x, point.z)
        val hint = when {
            positions.a == null -> "\nTap the floor to place Actor A"
            positions.b == null -> "\nTap the floor to place Actor B"
            else -> ""
        }
        actorText.text = label("A", positions.a) + "\n" + label("B", positions.b) + hint
    }

    private fun switchSource(source: PoseSource?) {
        active?.stop()
        content.removeCallbacks(poseTimeout)
        active = source
        currentPose = null
        updateWarning()
        nextDisplayMs = 0L
        source?.start { pose ->
            runOnUiThread {
                if (active === source) acceptPose(pose, if (source === live) "" else "Replay · ")
            }
        }
    }

    private fun acceptPose(pose: CameraPose, prefix: String) {
        currentPose = pose
        coordinator.onCameraPose(pose)
        updateWarning()
        if (active === live) {
            content.removeCallbacks(poseTimeout)
            content.postDelayed(poseTimeout, 1000L)
        }
        val now = SystemClock.elapsedRealtime()
        if (now >= nextDisplayMs) {
            nextDisplayMs = now + 100
            status.text = String.format(
                Locale.US, "%s%s\nx %.3f m\nz %.3f m\nyaw %+.3f rad",
                prefix, pose.trackingState, pose.x, pose.z, pose.yawRad
            )
        }
    }

    private fun startReplay() {
        replayButton?.text = "Stop replay"
        switchSource(ReplayPoseSource(
            lifecycleScope,
            openCsv = { assets.open("table_walk.csv").bufferedReader() },
            onFinished = ::finishReplay
        ))
    }

    private fun finishReplay(message: String) {
        replayButton?.text = "Replay"
        status.text = message
        switchSource(if (cameraReady && !testActors) live else null)
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else if (!requested) {
            requested = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        if (running) return
        try {
            if (!session.resume(this)) {
                status.text = "Waiting for Google Play Services for AR…"
                return
            }
            running = true
            cameraReady = true
            if (active == null && !testActors) switchSource(live)
            val view = preview
            if (view != null) {
                view.onResume()
                return
            }
            val surface = GLSurfaceView(this)
            surface.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) actors.tap(event.x, event.y)
                true
            }
            surface.setEGLContextClientVersion(2)
            surface.setRenderer(PreviewRenderer(
                session,
                rotation = { surface.display?.rotation ?: 0 },
                onFrame = { frame ->
                    val hint = actors.onFrame(frame)
                    live.onFrame(frame)
                    val now = SystemClock.elapsedRealtime()
                    if (hint != null || now >= nextActorDisplayMs) {
                        nextActorDisplayMs = now + 100
                        runOnUiThread {
                            displayActors()
                            if (hint != null) Toast.makeText(this, hint, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onError = { runOnUiThread { showError(it) } }
            ))
            preview = surface
            content.addView(surface, 0)
        } catch (e: Exception) {
            showError(e)
        }
    }

    private fun showError(error: Exception) {
        Log.e("ArActivity", "AR camera failed", error)
        cameraReady = false
        if (active === live) switchSource(null)
        if (testActors || active is ReplayPoseSource) return
        status.text = "AR unavailable (${error.javaClass.simpleName}). Check Google Play Services for AR and reopen the app."
    }

    override fun onPause() {
        cameraReady = false
        switchSource(null)
        replayButton?.text = "Replay"
        if (running) {
            running = false
            preview?.onPause()
            session.pause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        actors.reset()
        session.close()
        super.onDestroy()
    }
}
