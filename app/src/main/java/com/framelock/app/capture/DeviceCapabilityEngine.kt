package com.framelock.app.capture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics as C
import android.hardware.camera2.CameraManager
import android.media.MediaCodecList
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import com.google.ar.core.ArCoreApk

internal data class DeviceCapabilityProfile(val cameras: List<LensInfo>, val report: String, val spatial: Boolean?, val gyro: Boolean)
internal object DeviceCapabilityEngine {
    @Volatile var depth: Boolean? = null
    fun thermal(context: Context) = if (Build.VERSION.SDK_INT>=29)
        context.getSystemService(PowerManager::class.java).currentThermalStatus else -1

    fun discover(context: Context): DeviceCapabilityProfile {
        val manager = context.getSystemService(CameraManager::class.java)
        val sensors = context.getSystemService(SensorManager::class.java)
        val gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)!=null
        val ar = runCatching { ArCoreApk.getInstance().checkAvailability(context) }.getOrNull()
        val lenses = mutableListOf<LensInfo>()
        val report = buildString {
            appendLine("${Build.MANUFACTURER} ${Build.MODEL} · API ${Build.VERSION.SDK_INT}")
            appendLine("ARCore $ar · Depth ${depth ?: "unknown until AR starts"}")
            appendLine("Gyro $gyro · Accelerometer ${sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)!=null} · Thermal ${thermal(context)}")
            val ids = runCatching { manager.cameraIdList }.getOrNull()
            if (ids == null) appendLine("Camera information unavailable")
            ids?.forEach { id ->
                runCatching {
                    val c = manager.getCameraCharacteristics(id)
                    val size = c[C.SENSOR_INFO_PHYSICAL_SIZE]
                    val focal = c[C.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]
                    val capabilities = c[C.REQUEST_AVAILABLE_CAPABILITIES]
                    val focus = c[C.LENS_INFO_MINIMUM_FOCUS_DISTANCE]
                    val lens = discoverLens(id,size?.width,focal?.firstOrNull(),focus,c[C.LENS_FACING]==C.LENS_FACING_BACK,c[C.CONTROL_AF_AVAILABLE_MODES])
                    lenses.add(lens)
                    val equivalent = lens.equivalent
                    appendLine("Camera $id · facing ${c[C.LENS_FACING]} · level ${c[C.INFO_SUPPORTED_HARDWARE_LEVEL]}")
                    if (Build.VERSION.SDK_INT>=28) appendLine("Physical IDs ${c.physicalCameraIds}")
                    if (Build.VERSION.SDK_INT>=30) appendLine("Zoom ${c[C.CONTROL_ZOOM_RATIO_RANGE]}")
                    if (Build.VERSION.SDK_INT>=33) appendLine("Dynamic range ${c[C.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES]?.supportedProfiles}")
                    appendLine("Sensor $size · focal mm ${focal?.joinToString()} · closest focus $focus D")
                    appendLine("RAW ${capabilities?.contains(C.REQUEST_AVAILABLE_CAPABILITIES_RAW)} · manual sensor ${capabilities?.contains(C.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)}")
                    appendLine("ISO ${c[C.SENSOR_INFO_SENSITIVITY_RANGE]} · shutter ns ${c[C.SENSOR_INFO_EXPOSURE_TIME_RANGE]} · AE ${c[C.CONTROL_AE_COMPENSATION_RANGE]}")
                    appendLine("Apertures ${c[C.LENS_INFO_AVAILABLE_APERTURES]?.joinToString()} · AWB ${c[C.CONTROL_AWB_AVAILABLE_MODES]?.joinToString()} · AF ${c[C.CONTROL_AF_AVAILABLE_MODES]?.joinToString()}")
                    appendLine("OIS ${c[C.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.joinToString()} · EIS ${c[C.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES]?.joinToString()}")
                    val map = c[C.SCALER_STREAM_CONFIGURATION_MAP]
                    appendLine("Formats ${map?.outputFormats?.joinToString()} · advertised FPS ${c[C.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]?.joinToString()}")
                    appendLine("Recorder sizes ${map?.getOutputSizes(MediaRecorder::class.java)?.joinToString()}")
                }.onFailure { appendLine("Camera $id partially unavailable") }
            }
            appendLine("Encoders "+runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder && it.supportedTypes.any { type -> type.startsWith("video/") } }.joinToString { it.name } }.getOrNull())
        }.replace("null","unknown")
        return DeviceCapabilityProfile(lenses,report,ar?.takeUnless { it.isUnknown }?.isSupported,gyro)
    }
}

internal object RuntimeStats {
    private var frames = 0L
    private var tracked = 0L
    private var total = 0L
    @Synchronized fun render(ns: Long, tracking: Boolean) {
        frames++
        if (tracking) tracked++
        total += ns
        if (frames%120L==0L) CameraDiagnostics.record("AR update and submit ${total/frames/1000} µs · tracking $tracked/$frames")
    }
}
