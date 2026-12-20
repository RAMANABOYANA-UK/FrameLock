package com.framelock.app.capture

internal enum class Mode { PHOTO, VIDEO }
internal enum class Stage { OPENING, READY, STARTING, RECORDING, SAVING, CLOSED }

// Used on the camera thread. Invalidate callbacks before releasing any output surface.
internal class CaptureState {
    var stage = Stage.OPENING
        private set

    fun transition(to: Stage): Boolean {
        val allowed = when (to) {
            Stage.OPENING -> false
            Stage.READY -> stage == Stage.OPENING || stage == Stage.STARTING
            Stage.STARTING -> stage == Stage.READY
            Stage.RECORDING -> stage == Stage.STARTING
            Stage.SAVING -> stage == Stage.READY || stage == Stage.RECORDING
            Stage.CLOSED -> stage != Stage.CLOSED
        }
        if (allowed) stage = to
        return allowed
    }
}

internal fun CaptureState.canCapture(mode: Mode, fps: Int) =
    stage == Stage.READY && (mode == Mode.PHOTO || fps > 0)

internal data class Format(val width: Int, val height: Int, val fps: Int, val bitrate: Int) {
    val ratio get() = width.toDouble() / height
    val pixels get() = width.toLong() * height
}

// Use a profile from this camera only if its exact output is also in the stream map.
internal fun videoOptions(profiles: List<Format>, outputs: Set<Pair<Int, Int>>): List<Format> =
    profiles.filter { it.width to it.height in outputs && it.width <= 1920 && it.height <= 1080 &&
        it.fps in 1..30 && it.bitrate > 0 }
        .distinctBy { it.width to it.height }
        .sortedWith(compareByDescending<Format> { it.fps == 30 }.thenByDescending { it.pixels })

internal fun outputRotation(sensor: Int, display: Int) = (sensor - display + 360) % 360

internal const val RESERVE_BYTES = 32L * 1024 * 1024

internal fun recordingBudget(freeBytes: Long, bitrate: Int): Long {
    val usable = freeBytes - RESERVE_BYTES
    // Allow room for at least five seconds of video plus audio and MP4 overhead.
    return if (usable < (bitrate.toLong() + 256_000) * 5 / 8) 0 else usable
}

internal fun selectAeRange(fps: Int, ranges: List<IntRange>): IntRange? =
    ranges.filter { fps in it }.minWithOrNull(
        compareBy<IntRange> { it.last }.thenByDescending { it.first }
    )

internal fun stillProcessingMode(available: IntArray?, wanted: Int): Int? =
    wanted.takeIf { available?.contains(it) == true }

/** Enumerate only camera-advertised sizes and verify each candidate against an AVC encoder. */
internal fun adaptiveVideoOptions(
    profiles: List<Format>,
    outputs: Set<Pair<Int, Int>>,
    rates: List<Int>,
    supported: (Format) -> Boolean
): List<Format> {
    val candidates = videoOptions(profiles, outputs) + outputs
        .filter { (w, h) -> w in 320..1920 && h in 240..1080 }
        .flatMap { (w, h) -> rates.map { rate ->
            Format(w, h, rate, (w.toLong() * h * rate / 6).coerceIn(500_000, 12_000_000).toInt())
        } }
    return candidates.distinctBy { Triple(it.width, it.height, it.fps) }
        .filter(supported)
        .sortedWith(compareByDescending<Format> { it.fps == 30 }.thenByDescending { it.pixels }.thenByDescending { it.fps })
}

/** User-visible recording status reflects the configured streams after any retry. */
internal fun captureNotice(intendedAudio: Boolean, actualAudio: Boolean, analysisAvailable: Boolean): String? =
    listOfNotNull(
        "Audio unavailable · recording silently".takeIf { intendedAudio && !actualAudio },
        "Frame analysis unavailable".takeIf { !analysisAvailable }
    ).joinToString(" · ").ifEmpty { null }
