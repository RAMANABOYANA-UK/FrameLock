package com.framelock.app.ar

import android.app.Activity
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session

internal class ArSession {
    private var session: Session? = null
    val activeSession: Session? get() = session
    private var installRequested = false
    @Volatile var frameMemorySessionId = java.util.UUID.randomUUID().toString()
        private set
    private var wasTracking = false
    @Volatile var frameMemoryCameraId: String? = null
        private set
    @Volatile var sensorOrientationDegrees: Int? = null
        private set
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
                com.framelock.app.capture.DeviceCapabilityEngine.depth = depthEnabled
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
        frameMemoryCameraId = active.cameraConfig.cameraId
        sensorOrientationDegrees = runCatching {
            activity.getSystemService(CameraManager::class.java)
                .getCameraCharacteristics(active.cameraConfig.cameraId)
                .get(CameraCharacteristics.SENSOR_ORIENTATION)
        }.getOrNull()
        frameMemorySessionId = java.util.UUID.randomUUID().toString()
        wasTracking = false
        onReady(active)
        return true
    }

    fun update(texture: Int, rotation: Int, width: Int, height: Int): Frame {
        val active = checkNotNull(session)
        active.setCameraTextureName(texture)
        active.setDisplayGeometry(rotation, width, height)
        val frame = active.update()
        val tracking = frame.camera.trackingState == com.google.ar.core.TrackingState.TRACKING
        if (wasTracking && !tracking) frameMemorySessionId = java.util.UUID.randomUUID().toString()
        wasTracking = tracking
        return frame
    }

    fun pause() = session?.pause()

    fun close() {
        session?.close()
        session = null
    }
}
