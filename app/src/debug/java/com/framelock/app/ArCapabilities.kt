package com.framelock.app

import android.app.AlertDialog
import android.widget.Button
import android.widget.LinearLayout
import com.google.ar.core.CameraConfig
import com.google.ar.core.Config
import com.google.ar.core.Session

internal class ArCapabilities {
    fun summary() = report
    private var report = "Waiting for an ARCore camera session."

    fun attach(panel: LinearLayout) {
        panel.addView(Button(panel.context).apply {
            setText(R.string.ar_capabilities)
            isAllCaps = false
            setOnClickListener {
                AlertDialog.Builder(context)
                    .setTitle("ARCore support · Debug")
                    .setMessage(report)
                    .setPositiveButton("Close", null)
                    .show()
            }
        })
    }

    // Snapshot once per resume before GL updates start. Never retain or configure the session.
    fun refresh(session: Session) {
        report = try {
            val camera = session.cameraConfig
            val size = camera.imageSize
            val fps = camera.fpsRange
            val rear = camera.facingDirection == CameraConfig.FacingDirection.BACK
            val light = session.config.lightEstimationMode
            buildString {
                fun feature(label: String, supported: Boolean) {
                    appendLine("$label     ${if (supported) "Yes" else "No"}")
                }
                feature("Depth (AUTOMATIC)", session.isDepthModeSupported(Config.DepthMode.AUTOMATIC))
                feature("Raw depth", session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY))
                feature("Scene semantics", session.isSemanticModeSupported(Config.SemanticMode.ENABLED))
                // No dedicated probes in ARCore 1.46. Session.isSupported(Config) always returns true.
                feature("Instant placement *", rear)
                feature("Light estimation *", light != Config.LightEstimationMode.DISABLED || rear)
                appendLine()
                appendLine("Camera image     ${size.width} × ${size.height} px")
                val range = if (fps.lower == fps.upper) fps.lower.toString() else "${fps.lower}–${fps.upper}"
                appendLine("Configured rate     $range fps")
                appendLine()
                append("* Inferred from the camera and session configuration. ")
                append("ARCore has no direct support query for these two features.")
            }
        } catch (e: RuntimeException) {
            "Capability query unavailable — ${e.javaClass.simpleName}"
        }
    }
}
