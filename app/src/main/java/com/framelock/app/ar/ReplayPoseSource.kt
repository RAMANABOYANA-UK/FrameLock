package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import java.io.Reader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource

internal class ReplayPoseSource(
    private val scope: CoroutineScope,
    private val openCsv: () -> Reader,
    private val onFinished: (String) -> Unit
) : PoseSource {
    private var playback: Job? = null

    override fun start(emit: (CameraPose) -> Unit) {
        stop()
        playback = scope.launch {
            val poses = try {
                withContext(Dispatchers.IO) { openCsv().use(::parsePoseCsv) }
            } catch (e: Exception) {
                ensureActive()
                onFinished("Replay failed: ${e.message}")
                return@launch
            }
            val start = TimeSource.Monotonic.markNow()
            for (pose in poses) {
                val offset = pose.timestampMs - poses.first().timestampMs
                delay(offset - start.elapsedNow().inWholeMilliseconds)
                ensureActive()
                emit(pose)
            }
            onFinished("Replay complete")
        }
    }

    override fun stop() {
        playback?.cancel()
        playback = null
    }
}

internal fun parsePoseCsv(reader: Reader): List<CameraPose> {
    val poses = mutableListOf<CameraPose>()
    val input = reader.buffered()
    val header = input.readLine()?.removePrefix("\uFEFF")?.split(',')?.map { it.trim() }
    require(header == listOf("timestampMs", "x", "y", "z", "yawRad", "tracking")) {
        "Expected timestampMs,x,y,z,yawRad,tracking"
    }
    input.lineSequence().forEachIndexed { index, line ->
        if (line.isBlank()) return@forEachIndexed
        val row = index + 2
        val fields = line.split(',').map { it.trim() }
        require(fields.size == 6) { "Row $row requires six fields" }
        val timestamp = fields[0].toLongOrNull()
        require(timestamp != null && timestamp >= (poses.lastOrNull()?.timestampMs ?: 0L)) {
            "Row $row requires a nonnegative, nondecreasing timestamp"
        }
        fun number(column: Int) = fields[column].toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: throw IllegalArgumentException("Invalid number at row $row, column ${column + 1}")

        number(2) // Validate height even though CameraPose only stores ground-plane coordinates.
        val tracking = TrackingState.values().firstOrNull { it.name == fields[5] }
            ?: throw IllegalArgumentException("Invalid tracking state at row $row")
        poses += CameraPose(timestamp, number(1), number(3), number(4), tracking)
    }
    require(poses.isNotEmpty()) { "No poses in CSV" }
    return poses
}
