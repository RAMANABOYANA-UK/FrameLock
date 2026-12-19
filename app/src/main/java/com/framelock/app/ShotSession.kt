package com.framelock.app

import com.framelock.app.ar.ActorPositions
import com.framelock.core.continuity.ContinuityCoordinator
import com.framelock.core.continuity.LockResult
import com.framelock.core.continuity.ScriptParser
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.LegalSide
import com.framelock.core.model.LineEvaluation
import com.framelock.core.model.ScenePlan
import com.framelock.core.model.TakeReview
import com.framelock.core.model.TrackingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

@kotlinx.serialization.Serializable
internal data class Take(
    val review: TakeReview,
    val number: Int,
    val actors: ActorPositions,
    val legalSide: LegalSide,
    val path: List<CameraPose>,
    val rehearsal: Boolean,
    val framesChecked: Int,
    val savedAt: Long = System.currentTimeMillis(),
    val sceneTitle: String = ""
) {
    @kotlinx.serialization.Transient val startMs = path.firstOrNull()?.timestampMs ?: 0L
    @kotlinx.serialization.Transient val durationMs = (path.lastOrNull()?.timestampMs ?: startMs) - startMs

    fun poseAt(fraction: Float): CameraPose? {
        if (path.isEmpty()) return null
        val time = startMs + (durationMs * fraction.coerceIn(0f, 1f)).toLong()
        val index = path.binarySearchBy(time) { it.timestampMs }
        return path[if (index >= 0) index else (-index - 2).coerceAtLeast(0)]
    }
}

internal data class FinderState(
    val scene: ScenePlan,
    val shotIndex: Int = 0,
    val actors: ActorPositions = ActorPositions(),
    val locked: Set<Int> = emptySet(),
    val pose: CameraPose? = null,
    val evaluation: LineEvaluation? = null,
    val recording: Boolean = false,
    val elapsedMs: Long = 0,
    val replayDurationMs: Long = 0,
    val busy: Boolean = false,
    val takes: List<Take> = emptyList(),
    val lockPoses: Map<Int, CameraPose> = emptyMap(),
    val lockedTargets: Map<Int, com.framelock.core.model.Vec2> = emptyMap()
) {
    val shot get() = scene.shots[shotIndex]
    val ready get() = pose?.trackingState == TrackingState.TRACKING
    val hasLock get() = shot.shotNumber in locked
    val warning get() = lineWarning(evaluation?.state, pose?.trackingState)
    val idle get() = !recording && !busy
    val nextTake get() = takes.count { it.review.shotNumber == shot.shotNumber } + 1

    fun spatialRoute(subject: com.framelock.core.model.Vec2?): com.framelock.app.ar.gl.Route? {
        val start = lockPoses[shot.shotNumber]?.let { with(it) {
            com.framelock.app.ar.gl.GuidePose(x,heightM,z,yawRad,pitchRad)
        } } ?: return null
        val current = pose?.takeIf { ready }?.let { with(it) {
            com.framelock.app.ar.gl.GuidePose(x,heightM,z,yawRad,pitchRad)
        } } ?: return null
        if (!hasLock || subject == null) return null
        val movement = shot.shotTypeId
        val moving = movement in setOf("dolly","dolly_in","dolly_out","push_in","pull_out",
            "arc","orbit","tracking","truck","pedestal","pan","tilt","whip_pan")
        val target = lockedTargets[shot.shotNumber]
        return com.framelock.app.ar.gl.route(movement,start,current,subject,
            override = if (!moving) target?.let { start.copy(x=it.x,z=it.z) } else null)
    }
}

/** Each mode owns its own locks and reviews. Rehearsal poses must never enter a live take. */
internal class ShotSession(val rehearsal: Boolean) {
    private var engine = ContinuityCoordinator(ScriptParser())
    fun target(number: Int) = engine.lockedSpotForShot(number)
    private var original = engine.scenePlan.value
    private val mutable = MutableStateFlow(FinderState(engine.scenePlan.value))
    val state = mutable.asStateFlow()
    private val current get() = mutable.value
    private val samples = mutableListOf<CameraPose>()
    private var latest: CameraPose? = null
    private val lockPoses = mutableMapOf<Int, CameraPose>()

    fun captureContext(number: Int): com.framelock.app.capture.CaptureSceneContext? {
        val shot = current.scene.shots.find { it.shotNumber == number } ?: return null
        val pose = lockPoses[number]
        return com.framelock.app.capture.CaptureSceneContext(
            current.scene.sceneId, shot, engine.sceneSetup.value, target(number),
            pose?.yawRad, pose?.pitchRad, if (rehearsal) "demo" else "AR rehearsal")
    }

    fun place(positions: ActorPositions) {
        if (current.actors.b != null && !current.actors.refining) return
        if (positions.refining || positions.a == null) {
            if (positions != current.actors) mutable.value = current.copy(actors = positions)
            return
        }
        positions.b?.let { engine.setActorSetup(ActorSetup(actorA = positions.a, actorB = it)) }
        mutable.value = current.copy(actors = positions)
    }

    fun reset() {
        if (!current.idle) return
        engine = ContinuityCoordinator(ScriptParser())
        lockPoses.clear()
        engine.openPlan(original)
        latest?.let(engine::onCameraPose)
        mutable.value = FinderState(engine.scenePlan.value, pose = latest)
    }

    fun openPlan(plan: ScenePlan) {
        check(current.idle)
        val marks = current.actors
        original = plan
        reset()
        if (rehearsal) {
            place(marks)
            lock(all = true)
        }
    }

    fun select(index: Int) {
        if (current.idle && engine.selectShot(index)) sync()
    }

    fun intentional(enabled: Boolean) {
        if (current.idle && engine.setIntentionalCross(enabled)) sync()
    }

    fun lock(all: Boolean): LockResult {
        if (current.actors.refining) return LockResult.NeedActors
        if (!current.idle) return LockResult.Busy
        if (latest?.trackingState != TrackingState.TRACKING) return LockResult.NoTracking
        val result = if (all) engine.lockAllFromMaster() else engine.lockShot(current.shotIndex)
        if (result is LockResult.Locked) {
            latest?.let { pose ->
                if (all) engine.lockedSpots.value.keys.forEach { lockPoses[it] = pose }
                else lockPoses[result.shotNumber] = pose
            }
            sync()
        }
        return result
    }

    private fun sync() {
        mutable.value = current.copy(
            scene = engine.scenePlan.value,
            shotIndex = engine.activeShotIndex.value,
            locked = engine.lockedSpots.value.keys,
            lockPoses = lockPoses.toMap(),
            lockedTargets = engine.lockedSpots.value.toMap(),
            evaluation = engine.liveEvaluation.value
        )
    }

    fun onPose(pose: CameraPose) {
        if (current.busy) return
        latest = pose
        // The engine receives every frame. Keep a lighter track for scrubbing and UI updates.
        engine.onCameraPose(pose)
        val evaluation = engine.liveEvaluation.value
        val previous = current.pose
        if (previous != null && pose.timestampMs - previous.timestampMs in 0L..65L &&
            pose.trackingState == previous.trackingState && evaluation?.state == current.evaluation?.state
        ) return
        if (current.recording) samples.add(pose)
        mutable.value = current.copy(
            pose = pose, evaluation = evaluation,
            elapsedMs = samples.firstOrNull()?.let { (pose.timestampMs - it.timestampMs).coerceAtLeast(0) } ?: 0
        )
    }

    fun loseTracking() {
        latest = null
        mutable.value = current.copy(pose = null, evaluation = null)
    }

    fun start(replayDurationMs: Long = 0): Boolean {
        val initial = latest ?: return false
        if (!current.idle || initial.trackingState != TrackingState.TRACKING ||
            !engine.startTakeRecording()) return false
        samples.clear()
        samples.add(initial)
        engine.onCameraPose(initial)
        mutable.value = current.copy(recording = true, elapsedMs = 0, replayDurationMs = replayDurationMs)
        return true
    }

    suspend fun finish(analyze: suspend () -> List<FrameVisionObservation> = { emptyList() }): Boolean {
        if (!current.recording) return false
        mutable.value = current.copy(recording = false, busy = true)
        latest?.takeIf { it.timestampMs > samples.last().timestampMs }?.let(samples::add)
        val path = samples.toList()
        samples.clear()
        try {
            val observations = analyze()
            val review = withContext(Dispatchers.Default) {
                engine.stopTakeAndAnalyze(visionObservations = observations)
            } ?: return false
            val take = Take(review, current.nextTake, current.actors, current.shot.legalSide, path,
                rehearsal, observations.size, sceneTitle = current.scene.title)
            mutable.value = current.copy(takes = current.takes + take)
            return true
        } finally {
            mutable.value = current.copy(busy = false, elapsedMs = 0, replayDurationMs = 0)
        }
    }

    suspend fun keepIntentional(index: Int) {
        val take = current.takes.getOrNull(index) ?: return
        val shot = take.review.shotNumber
        if (!current.idle || index != current.takes.indexOfLast { it.review.shotNumber == shot }) return
        mutable.value = current.copy(busy = true)
        try {
            val updated = withContext(Dispatchers.Default) {
                engine.keepLatestTakeAsIntentional(shot)
            } ?: return
            val takes = current.takes.toMutableList()
            takes[index] = take.copy(review = updated)
            mutable.value = current.copy(takes = takes)
        } finally {
            mutable.value = current.copy(busy = false)
        }
    }
}

/** Repeat the safe approach in reverse for a second rehearsal that stays on the master side. */
internal fun safeReturnPath(walk: List<CameraPose>): List<CameraPose> {
    val approach = walk.takeWhile { it.z > 0.5 }
    require(approach.size >= 2)
    val turn = approach.last().timestampMs
    return approach + approach.dropLast(1).asReversed().map { it.copy(timestampMs = 2 * turn - it.timestampMs) }
}
