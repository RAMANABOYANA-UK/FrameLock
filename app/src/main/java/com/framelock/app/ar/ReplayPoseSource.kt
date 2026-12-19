package com.framelock.app.ar

import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import java.io.Reader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

internal class ReplayPoseSource(
    private val scope: CoroutineScope,
    private val openCsv: () -> Reader,
    private val onFinished: (String) -> Unit,
    private val preparedPoses: List<CameraPose>? = null
) : PoseSource {
    constructor(scope: CoroutineScope, poses: List<CameraPose>, onFinished: () -> Unit) : this(scope, { error("Prepared replay") }, { onFinished() }, poses)
    private var playback: Job? = null

    override fun start(emit: (CameraPose) -> Unit) {
        stop()
        playback = scope.launch {
            val poses = try {
                preparedPoses ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { openCsv().use(::parsePoseCsv) }
            } catch (e: Exception) {
                ensureActive()
                onFinished("Replay failed: ${e.message}")
                return@launch
            }
            val start = TimeSource.Monotonic.markNow()
            // The first sample is already the locked starting point.
            for (pose in if (preparedPoses != null) poses.drop(1) else poses) {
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
    val required = setOf("timestampMs", "x", "y", "z", "yawRad", "tracking")
    val allowed = required + setOf("pitchRad", "heightM")
    require(header != null && header.containsAll(required) &&
        header.all { it in allowed } && header.distinct().size == header.size) {
        "Expected timestampMs,x,y,z,yawRad,tracking with optional pitchRad and heightM"
    }
    val columns = header.withIndex().associate { it.value to it.index }
    input.lineSequence().forEachIndexed { index, line ->
        if (line.isBlank()) return@forEachIndexed
        val row = index + 2
        val fields = line.split(',').map { it.trim() }
        require(fields.size == header.size) { "Row $row requires ${header.size} fields" }
        val timestamp = fields[columns.getValue("timestampMs")].toLongOrNull()
        require(timestamp != null && timestamp >= (poses.lastOrNull()?.timestampMs ?: 0L)) {
            "Row $row requires a nonnegative, nondecreasing timestamp"
        }
        fun number(column: Int) = fields[column].toDoubleOrNull()?.takeIf { it.isFinite() }
            ?: throw IllegalArgumentException("Invalid number at row $row, column ${column + 1}")

        number(columns.getValue("y")) // Legacy y was validated but never used as heightM.
        val tracking = TrackingState.values().firstOrNull { it.name == fields[columns.getValue("tracking")] }
            ?: throw IllegalArgumentException("Invalid tracking state at row $row")
        poses += CameraPose(
            timestamp, number(columns.getValue("x")), number(columns.getValue("z")),
            number(columns.getValue("yawRad")), tracking,
            pitchRad = columns["pitchRad"]?.let(::number) ?: 0.0,
            heightM = columns["heightM"]?.let(::number) ?: 0.0
        )
    }
    require(poses.isNotEmpty()) { "No poses in CSV" }
    return poses
}
