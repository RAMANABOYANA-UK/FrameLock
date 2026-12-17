package com.framelock.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.framelock.app.ar.ArSession
import com.framelock.app.ar.CameraPoseMapper
import com.framelock.app.ar.PreviewRenderer
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.ScriptParser
import java.util.Locale

class ArActivity : ComponentActivity() {
    private val session = ArSession()
    private val mapper = CameraPoseMapper()
    private val coordinator = ContinuityCoordinator(ScriptParser())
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
            val view = preview
            if (view != null) {
                view.onResume()
                return
            }
            val surface = GLSurfaceView(this)
            surface.setEGLContextClientVersion(2)
            surface.setRenderer(PreviewRenderer(
                session,
                rotation = { surface.display?.rotation ?: 0 },
                onFrame = { frame ->
                    val pose = mapper.fromFrame(frame)
                    coordinator.onCameraPose(pose)
                    // Throttle only the readout, never the coordinator.
                    val now = SystemClock.elapsedRealtime()
                    if (now >= nextDisplayMs) {
                        nextDisplayMs = now + 100
                        runOnUiThread {
                            if (running) status.text = String.format(
                                Locale.US, "%s\nx %.3f m   z %.3f m\nyaw %+.3f rad",
                                pose.trackingState, pose.x, pose.z, pose.yawRad
                            )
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
        if (running) {
            running = false
            preview?.onPause()
            session.pause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        session.close()
        super.onDestroy()
    }
}
