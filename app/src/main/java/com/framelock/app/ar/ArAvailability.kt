package com.framelock.app.ar

import android.content.Context
import com.framelock.app.capture.CameraDiagnostics
import com.google.ar.core.ArCoreApk

internal enum class ArAvailability(val reason: String) {
    SUPPORTED_INSTALLED("Place the camera"),
    SUPPORTED_APK_OLD("AR services need an update"),
    NOT_INSTALLED("AR services required"),
    UNSUPPORTED("AR not supported on this device"),
    UNKNOWN("AR services required");

    val canOpen get() = this == SUPPORTED_INSTALLED
    val canInstall get() = this == NOT_INSTALLED || this == SUPPORTED_APK_OLD
}

internal fun classifyArAvailability(value: ArCoreApk.Availability?): ArAvailability = when (value) {
    ArCoreApk.Availability.SUPPORTED_INSTALLED -> ArAvailability.SUPPORTED_INSTALLED
    ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD -> ArAvailability.SUPPORTED_APK_OLD
    ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED -> ArAvailability.NOT_INSTALLED
    ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE -> ArAvailability.UNSUPPORTED
    else -> ArAvailability.UNKNOWN
}

internal fun checkArAvailability(context: Context): ArAvailability {
    val availability = try {
        ArCoreApk.getInstance().checkAvailability(context)
    } catch (failure: Exception) {
        CameraDiagnostics.record("AR availability query failed: ${failure.javaClass.simpleName}")
        null
    } catch (failure: LinkageError) {
        CameraDiagnostics.record("AR runtime unavailable: ${failure.javaClass.simpleName}")
        null
    }
    return classifyArAvailability(availability)
}
