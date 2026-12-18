package com.framelock.app.ar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.framelock.app.BuildConfig
import com.framelock.core.model.MotionSample

/** Registered on the Activity's main thread, as are start/stop and frame alignment. */
internal class GyroRecorder(context: Context, private val emit: (MotionSample) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val sensor = manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val clock = MotionClock()
    private var enabled = false
    private var requested = false
    var events = 0L
        private set
    val registration get() = when {
        sensor == null -> "unavailable"
        enabled -> "registered"
        requested -> "registration_failed"
        else -> "off"
    }
    private var sinceNs = 0L

    fun setActive(active: Boolean, retry: Boolean = false) {
        if (active == requested && !(retry && active && !enabled)) return
        requested = active
        if (active) {
            sinceNs = SystemClock.elapsedRealtimeNanos()
            enabled = sensor != null && manager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) == true
        } else {
            enabled = false
            manager?.unregisterListener(this)
            clock.reset()
        }
    }

    fun align(frameMs: Long, elapsedNs: Long) = clock.align(frameMs, elapsedNs)

    override fun onSensorChanged(event: SensorEvent) {
        if (BuildConfig.DEBUG) events++
        if (!enabled || event.timestamp < sinceNs) return
        val v = event.values
        clock.sample(event.timestamp, v[0], v[1], v[2])?.let(emit)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
