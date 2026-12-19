package com.framelock.app

// ARCore gamma-space pixel intensity, not a lux measurement. Tune on device.
internal const val DARK_THRESHOLD = 0.25f

internal enum class AmbientLight { UNAVAILABLE, DARK, ABOVE_THRESHOLD }

internal fun ambientLight(intensity: Float?): AmbientLight = when {
    intensity == null || intensity !in 0f..1f -> AmbientLight.UNAVAILABLE
    intensity < DARK_THRESHOLD -> AmbientLight.DARK
    else -> AmbientLight.ABOVE_THRESHOLD
}
