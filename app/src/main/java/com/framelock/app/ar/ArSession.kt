package com.framelock.app.ar

import android.app.Activity
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session

internal class ArSession {
    private var session: Session? = null
    private var installRequested = false
    var depthEnabled = false
        private set

    // Lifecycle calls run on the UI thread while the GL thread is paused.
    fun resume(activity: Activity, onReady: (Session) -> Unit = {}): Boolean {
        if (session == null) {
            if (ArCoreApk.getInstance().checkAvailability(activity) ==
                ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE) {
                throw UnsupportedOperationException("This phone does not support ARCore")
            }
            val status = ArCoreApk.getInstance().requestInstall(activity, !installRequested)
            if (status == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                installRequested = true
                return false
            }
            val created = Session(activity.applicationContext)
            try {
                depthEnabled = created.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                created.configure(created.config.apply {
                    if (depthEnabled) depthMode = Config.DepthMode.AUTOMATIC
                    lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
                    instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
                })
                session = created
            } catch (e: Exception) {
                created.close()
                throw e
            }
        }
        val active = checkNotNull(session)
        active.resume()
        onReady(active)
        return true
    }

    fun update(texture: Int, rotation: Int, width: Int, height: Int): Frame {
        val active = checkNotNull(session)
        active.setCameraTextureName(texture)
        active.setDisplayGeometry(rotation, width, height)
        return active.update()
    }

    fun pause() = session?.pause()

    fun close() {
        session?.close()
        session = null
    }
}
