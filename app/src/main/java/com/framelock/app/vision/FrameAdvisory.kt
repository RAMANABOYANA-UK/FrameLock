package com.framelock.app.vision

/** Scene-level hints only. Shadows and highlights may be intentional. */
internal fun frameAdvisory(frame: CameraAnalysisFrame): String? {
    val pixels = frame.image?.pixels ?: return null
    if (pixels.size < 256) return null
    var shadows = 0
    var highlights = 0
    for (sample in pixels) {
        val y = sample.toInt() and 255
        if (y < 32) shadows++
        if (y > 230) highlights++
    }
    return when {
        shadows > pixels.size * .7 -> "Deep shadows · Try more light"
        highlights > pixels.size * .7 -> "Bright highlights · Check exposure"
        // Camera2 CONTROL_AF_STATE_NOT_FOCUSED_LOCKED
        frame.captureMetadata?.afState == 5 -> "Focus did not lock · Try moving back"
        else -> null
    }
}
