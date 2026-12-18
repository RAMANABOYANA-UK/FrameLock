package com.framelock.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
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
import com.framelock.app.ar.PreviewRenderer
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.ShotLibrary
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

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) status.text = "Camera permission denied. Enable Camera in app settings, then return."
        else if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val count = ShotLibrary.load().size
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
            textSize = 17f
            setPadding(32, 32, 32, 32)
            text = "Starting AR…"
        }
        content.addView(status, FrameLayout.LayoutParams(-1, -2))
        setContentView(content)
        addActorControls()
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
            actors.reset()
            // The coordinator has no clearActorSetup API.
            coordinator = ContinuityCoordinator(ScriptParser())
            heightA.isChecked = true
            heightB.isChecked = true
            displayActors()
        }
        if (BuildConfig.DEBUG) {
            action("Test actors") {
                actors.placeTestActors()
                displayActors()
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
        active = source
        nextDisplayMs = 0L
        source?.start { pose ->
            coordinator.onCameraPose(pose)
            val now = SystemClock.elapsedRealtime()
            if (now >= nextDisplayMs) {
                nextDisplayMs = now + 100
                runOnUiThread {
                    if (active === source) {
                        val prefix = if (source === live) "" else "Replay · "
                        status.text = String.format(
                            Locale.US, "%s%s\nx %.3f m   z %.3f m\nyaw %+.3f rad",
                            prefix, pose.trackingState, pose.x, pose.z, pose.yawRad
                        )
                    }
                }
            }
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
        switchSource(if (running) live else null)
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
            if (active == null) switchSource(live)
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
        status.text = "AR unavailable (${error.javaClass.simpleName}). Check Google Play Services for AR and reopen the app."
    }

    override fun onPause() {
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
