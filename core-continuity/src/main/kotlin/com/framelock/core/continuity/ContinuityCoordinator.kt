package com.framelock.core.continuity

import com.framelock.core.model.ActorSetup
import com.framelock.core.model.CameraPose
import com.framelock.core.model.FrameVisionObservation
import com.framelock.core.model.LineEvaluation
import com.framelock.core.model.MotionSample
import com.framelock.core.model.ScenePlan
import com.framelock.core.model.SceneSetup
import com.framelock.core.model.ShotPlan
import com.framelock.core.model.TakeReview
import com.framelock.core.model.TrackingState
import com.framelock.core.model.Vec2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe integration hub connecting:
 * - Member 1 (ARCore/Camera2): pushes ActorSetup and live CameraPose stream on camera/GL threads.
 * - Member 2 (Logic/AI): runs per-shot ActionLineMonitor, ShotLocker, ScriptParser, and TakeAnalyzer.
 * - Member 3 (Compose UI): observes scenePlan, per-shot locked spots, liveLineEvaluation, and per-shot TakeReviews.
 *
 * Each shot owns four independent pieces of state:
 * 1. Locked camera spot (`lockedSpots[shotNumber]`)
 * 2. Legal side derived from that spot (`scenePlan.shots[i].legalSide`)
 * 3. Its own `ActionLineMonitor` (`monitorsByShot[shotNumber]`, created only after the shot is locked)
 * 4. Its own take pose log & review list (`reviewsByShot[shotNumber]`)
 */
class ContinuityCoordinator(
    private val scriptParser: ScriptParser,
    private val takeAnalyzer: TakeAnalyzer = TakeAnalyzer()
) {
    private data class TakeSnapshot(
        val setup: SceneSetup,
        val shot: ShotPlan,
        val poses: List<CameraPose>,
        val vision: List<FrameVisionObservation>,
        val previousShot: ShotPlan?,
        val previousLockedSpot: Vec2?,
        val lockedSpot: Vec2?,
        val motionSamples: List<MotionSample> = emptyList(),
        val measuredDistance: MeasuredDistance? = null
    )

    private val stateLock = Any()

    private val _scenePlan = MutableStateFlow(DemoSceneProvider.cafeScene())
    val scenePlan: StateFlow<ScenePlan> = _scenePlan.asStateFlow()

    private val _activeShotIndex = MutableStateFlow(0)
    val activeShotIndex: StateFlow<Int> = _activeShotIndex.asStateFlow()

    private val _actorSetup = MutableStateFlow<ActorSetup?>(null)
    val actorSetup: StateFlow<ActorSetup?> = _actorSetup.asStateFlow()
    private val _sceneSetup = MutableStateFlow<SceneSetup?>(null)
    val sceneSetup: StateFlow<SceneSetup?> = _sceneSetup.asStateFlow()

    private val _lockedSpots = MutableStateFlow<Map<Int, Vec2>>(emptyMap())
    val lockedSpots: StateFlow<Map<Int, Vec2>> = _lockedSpots.asStateFlow()

    private val _liveEvaluation = MutableStateFlow<LineEvaluation?>(null)
    val liveEvaluation: StateFlow<LineEvaluation?> = _liveEvaluation.asStateFlow()

    private val _reviewsByShot = MutableStateFlow<Map<Int, List<TakeReview>>>(emptyMap())
    val reviewsByShot: StateFlow<Map<Int, List<TakeReview>>> = _reviewsByShot.asStateFlow()

    private val _lastTakeReview = MutableStateFlow<TakeReview?>(null)
    val lastTakeReview: StateFlow<TakeReview?> = _lastTakeReview.asStateFlow()

    private val _recordingShotNumber = MutableStateFlow<Int?>(null)
    val recordingShotNumber: StateFlow<Int?> = _recordingShotNumber.asStateFlow()

    // All fields below are guarded exclusively by stateLock.
    private val monitorsByShot = mutableMapOf<Int, ActionLineMonitor>()
    private val activeTakePosesByShot = mutableMapOf<Int, MutableList<CameraPose>>()
    private val lastTakeSnapshotByShot = mutableMapOf<Int, TakeSnapshot>()
    private var latestCameraPose: CameraPose? = null
    private val takeMotion = mutableListOf<MotionSample>()
    private val takeDepth = mutableListOf<MeasuredDistance>()
    private val liveMotion = ArrayDeque<MotionSample>()
    private var activeRecordingShotNumber: Int? = null
    private var sceneGeneration: Long = 0L

    data class SampleCounts(val poses: Int, val tracked: Int, val gyro: Int)

    /** Count the actual buffers under the same lock as Start, Stop and sample delivery. */
    fun recordingCounts(): SampleCounts? = synchronized(stateLock) {
        val number = activeRecordingShotNumber ?: return@synchronized null
        counts(activeTakePosesByShot[number].orEmpty(), takeMotion)
    }

    fun snapshotCounts(shotNumber: Int): SampleCounts? = synchronized(stateLock) {
        lastTakeSnapshotByShot[shotNumber]?.let { counts(it.poses, it.motionSamples) }
    }

    private fun counts(poses: List<CameraPose>, motion: List<MotionSample>) =
        SampleCounts(poses.size, poses.count { it.trackingState == TrackingState.TRACKING }, motion.size)

    fun currentShot(): ShotPlan = synchronized(stateLock) {
        currentShotLocked()
    }

    fun reviewsForShot(shotNumber: Int): List<TakeReview> =
        _reviewsByShot.value[shotNumber].orEmpty()

    fun lockedSpotForShot(shotNumber: Int): Vec2? =
        _lockedSpots.value[shotNumber]

    fun loadDemoScene() {
        synchronized(stateLock) {
            resetSceneLocked(DemoSceneProvider.cafeScene())
        }
    }

    /** Load a locally selected library plan without a script request. */
    fun loadScene(plan: ScenePlan) = synchronized(stateLock) {
        require(plan.shots.isNotEmpty() && plan.shots.distinctBy { it.shotNumber }.size == plan.shots.size)
        check(activeRecordingShotNumber == null)
        resetSceneLocked(plan)
    }

    fun openPlan(plan: ScenePlan) = loadScene(plan)

    suspend fun parseScript(scriptText: String): ScriptParseResult {
        val result = scriptParser.parseScript(scriptText)
        synchronized(stateLock) {
            resetSceneLocked(result.scenePlan)
        }
        return result
    }

    /**
     * Switches the active shot. Returns false and ignores the switch if a take is currently
     * recording or if [index] is out of bounds.
     */
    fun selectShot(index: Int): Boolean {
        synchronized(stateLock) {
            if (activeRecordingShotNumber != null) return false
            val shots = _scenePlan.value.shots
            if (index !in shots.indices) return false
            _activeShotIndex.value = index
            evaluateLatestPoseLocked()
            return true
        }
    }

    /**
     * Called by Member 1 once Actor A and Actor B floor anchors are placed or moved.
     * Clears previous shot locks because the action line has moved.
     */
    fun setActorSetup(setup: ActorSetup) = setSceneSetup(setup.toSceneSetup())

    fun setSceneSetup(setup: SceneSetup) {
        synchronized(stateLock) {
            sceneGeneration++
            _sceneSetup.value = setup
            takeDepth.clear()
            takeMotion.clear()
            liveMotion.clear()
            _actorSetup.value = setup.dialoguePair()
            _lockedSpots.value = emptyMap()
            activeRecordingShotNumber = null
            _recordingShotNumber.value = null
            activeTakePosesByShot.clear()
            lastTakeSnapshotByShot.clear()
            rebuildAllMonitorsLocked()
            evaluateLatestPoseLocked()
        }
    }

    private fun lockWithoutAxis(index: Int?, requested: Vec2?): LockResult {
        val spot = requested ?: latestCameraPose?.takeIf { it.trackingState == TrackingState.TRACKING }?.position
            ?: return LockResult.NoTracking
        if (!spot.x.isFinite() || !spot.z.isFinite()) return LockResult.NoTracking
        val shots = _scenePlan.value.shots
        if (index == null) {
            _lockedSpots.value = shots.associate { it.shotNumber to spot }
            return LockResult.LockedWithoutAxis(0)
        }
        val shot = shots.getOrNull(index) ?: return LockResult.UnknownShot
        _lockedSpots.value = _lockedSpots.value + (shot.shotNumber to spot)
        return LockResult.LockedWithoutAxis(shot.shotNumber)
    }

    /** Locks a single shot from [cameraPos] (or the latest tracked ARCore pose if omitted). */
    fun lockShot(shotIndex: Int, cameraPos: Vec2? = null): LockResult {
        synchronized(stateLock) {
            if (activeRecordingShotNumber != null) return LockResult.Busy
            if (_sceneSetup.value?.isSingleSubject == true) return lockWithoutAxis(shotIndex, cameraPos)
            val setup = _actorSetup.value
            if (setup == null || !ActionLine.isValidAxis(setup)) return LockResult.NeedActors
            val spot = cameraPos
                ?: latestCameraPose?.takeIf { it.trackingState == TrackingState.TRACKING }?.position
                ?: return LockResult.NoTracking
            val outcome = ShotLocker.lock(
                scene = _scenePlan.value,
                shotIndex = shotIndex,
                setup = setup,
                cameraPos = spot
            )
            if (outcome.result is LockResult.Locked) {
                _scenePlan.value = outcome.scene
                val lockedShot = outcome.scene.shots[shotIndex]
                _lockedSpots.value = _lockedSpots.value + (lockedShot.shotNumber to spot)
                rebuildMonitorForShotLocked(lockedShot)
                evaluateLatestPoseLocked()
            }
            return outcome.result
        }
    }

    /** Locks every shot in the scene from the master camera spot. */
    fun lockAllFromMaster(masterPos: Vec2? = null): LockResult {
        synchronized(stateLock) {
            if (activeRecordingShotNumber != null) return LockResult.Busy
            if (_sceneSetup.value?.isSingleSubject == true) return lockWithoutAxis(null, masterPos)
            val setup = _actorSetup.value
            if (setup == null || !ActionLine.isValidAxis(setup)) return LockResult.NeedActors
            val spot = masterPos
                ?: latestCameraPose?.takeIf { it.trackingState == TrackingState.TRACKING }?.position
                ?: return LockResult.NoTracking
            val outcome = ShotLocker.lockAll(
                scene = _scenePlan.value,
                setup = setup,
                masterPos = spot
            )
            if (outcome.result is LockResult.Locked) {
                _scenePlan.value = outcome.scene
                _lockedSpots.value = outcome.scene.shots.associate { it.shotNumber to spot }
                rebuildAllMonitorsLocked()
                evaluateLatestPoseLocked()
            }
            return outcome.result
        }
    }

    /**
     * Called by Member 3 when the user toggles "Intentional cross" on the Shoot screen.
     * Ignored (returns false) while a take is actively recording so the shot's rule does not shift mid-take.
     */
    fun setIntentionalCross(enabled: Boolean, shotIndex: Int? = null): Boolean {
        synchronized(stateLock) {
            if (activeRecordingShotNumber != null) return false
            val shots = _scenePlan.value.shots
            val idx = shotIndex ?: _activeShotIndex.value
            if (idx !in shots.indices) return false
            val updatedShot = shots[idx].copy(intentionalLineCross = enabled)
            val mutableShots = shots.toMutableList()
            mutableShots[idx] = updatedShot
            _scenePlan.value = _scenePlan.value.copy(shots = mutableShots)
            monitorsByShot[updatedShot.shotNumber]?.setIntentionalCross(enabled)
            evaluateLatestPoseLocked()
            return true
        }
    }

    fun onMotionSample(sample: MotionSample) = synchronized(stateLock) {
        if (activeRecordingShotNumber != null) takeMotion.add(sample)
        liveMotion.addLast(sample)
        while (liveMotion.isNotEmpty() && liveMotion.first().timestampMs < sample.timestampMs - RuleRegistry.LIVE_WINDOW_MS)
            liveMotion.removeFirst()
    }

    fun recentMotionSamples(): List<MotionSample> = synchronized(stateLock) { liveMotion.toList() }
    fun clearLiveMotion() = synchronized(stateLock) { liveMotion.clear() }

    /** Called by Member 1 on every ARCore pose update (safe from any thread). */
    fun onCameraPose(pose: CameraPose) = onCameraPose(pose, null)

    fun onCameraPose(pose: CameraPose, depth: MeasuredDistance?) {
        synchronized(stateLock) {
            latestCameraPose = pose
            val recShot = activeRecordingShotNumber
            if (recShot != null) {
                activeTakePosesByShot.getOrPut(recShot) { mutableListOf() }.add(pose)
                if (depth != null && pose.trackingState == TrackingState.TRACKING) takeDepth.add(depth)
            }
            val currentShotNumber = currentShotLocked().shotNumber
            _liveEvaluation.value = monitorsByShot[currentShotNumber]?.evaluate(pose)
        }
    }

    /**
     * Starts recording a take for [shotIndex] (or the currently active shot).
     * Returns false if a take is already recording, [shotIndex] is invalid, actors aren't set,
     * or the shot's legal side has not been locked yet.
     */
    fun startTakeRecording(shotIndex: Int? = null): Boolean {
        synchronized(stateLock) {
            if (activeRecordingShotNumber != null) return false
            val shots = _scenePlan.value.shots
            val idx = shotIndex ?: _activeShotIndex.value
            if (idx !in shots.indices) return false
            val shotNumber = shots[idx].shotNumber
            if (_sceneSetup.value == null || shotNumber !in _lockedSpots.value) return false
            _activeShotIndex.value = idx
            activeTakePosesByShot[shotNumber] = mutableListOf()
            takeDepth.clear()
            takeMotion.clear()
            activeRecordingShotNumber = shotNumber
            _recordingShotNumber.value = shotNumber
            evaluateLatestPoseLocked()
            return true
        }
    }

    /**
     * Stops the active recording and analyzes the take.
     * Returns null if no take is currently recording (including a duplicate Stop tap).
     */
    fun stopTakeAndAnalyze(
        visionObservations: List<FrameVisionObservation>,
        intentionalCrossOverride: Boolean? = null
    ): TakeReview? {
        val snapshot: TakeSnapshot
        val useIntentional: Boolean
        val capturedGeneration: Long

        synchronized(stateLock) {
            val shotNumber = activeRecordingShotNumber ?: return null
            activeRecordingShotNumber = null
            _recordingShotNumber.value = null

            val setup = _sceneSetup.value ?: return null
            val shots = _scenePlan.value.shots
            val index = shots.indexOfFirst { it.shotNumber == shotNumber }
            val shot = shots.getOrNull(index) ?: return null
            val previous = shots.getOrNull(index - 1)
            val poses = activeTakePosesByShot.remove(shotNumber)?.toList().orEmpty()
            val monitorIntentional = monitorsByShot[shotNumber]?.isIntentionalCrossEnabled()
                ?: shot.intentionalLineCross
            useIntentional = intentionalCrossOverride ?: monitorIntentional
            capturedGeneration = sceneGeneration
            snapshot = TakeSnapshot(
                setup = setup,
                shot = shot,
                poses = poses,
                vision = visionObservations.toList(),
                previousShot = previous,
                previousLockedSpot = previous?.let { _lockedSpots.value[it.shotNumber] },
                lockedSpot = _lockedSpots.value[shotNumber],
                motionSamples = takeMotion.toList(),
                measuredDistance = takeDepth.takeDistance()
            )
            takeDepth.clear()
            takeMotion.clear()
            lastTakeSnapshotByShot[shotNumber] = snapshot
        }

        val review = takeAnalyzer.analyzeTake(
            setup = snapshot.setup,
            shot = snapshot.shot,
            poseLog = snapshot.poses,
            visionObservations = snapshot.vision,
            intentionalCrossOverride = useIntentional,
            previousShot = snapshot.previousShot,
            previousLockedSpot = snapshot.previousLockedSpot,
            lockedSpot = snapshot.lockedSpot,
            motionSamples = snapshot.motionSamples,
            measuredDistance = snapshot.measuredDistance
        )

        synchronized(stateLock) {
            if (sceneGeneration != capturedGeneration) return null
            val currentList = _reviewsByShot.value[snapshot.shot.shotNumber].orEmpty()
            _reviewsByShot.value = _reviewsByShot.value + (snapshot.shot.shotNumber to (currentList + review))
            _lastTakeReview.value = review
        }
        return review
    }

    /**
     * Re-evaluates the most recent take of [shotNumber] as an intentional line cross
     * (used by Member 3's one-tap "Keep as intentional" button on Take Review).
     */
    fun keepLatestTakeAsIntentional(shotNumber: Int): TakeReview? {
        val (snapshot, capturedGeneration) = synchronized(stateLock) {
            val snap = lastTakeSnapshotByShot[shotNumber] ?: return null
            if (snap.setup.isSingleSubject) return null
            snap to sceneGeneration
        }

        val updatedReview = takeAnalyzer.analyzeTake(
            setup = snapshot.setup,
            shot = snapshot.shot,
            poseLog = snapshot.poses,
            visionObservations = snapshot.vision,
            intentionalCrossOverride = true,
            previousShot = snapshot.previousShot,
            previousLockedSpot = snapshot.previousLockedSpot,
            lockedSpot = snapshot.lockedSpot,
            motionSamples = snapshot.motionSamples,
            measuredDistance = snapshot.measuredDistance
        )

        synchronized(stateLock) {
            if (sceneGeneration != capturedGeneration) return null
            val existing = _reviewsByShot.value[shotNumber].orEmpty()
            val updatedList = if (existing.isEmpty()) {
                listOf(updatedReview)
            } else {
                existing.dropLast(1) + updatedReview
            }
            _reviewsByShot.value = _reviewsByShot.value + (shotNumber to updatedList)
            if (_lastTakeReview.value?.shotNumber == shotNumber) {
                _lastTakeReview.value = updatedReview
            }
        }
        return updatedReview
    }

    private fun currentShotLocked(): ShotPlan {
        val shots = _scenePlan.value.shots
        val idx = _activeShotIndex.value.coerceIn(shots.indices)
        return shots[idx]
    }

    private fun resetSceneLocked(newScene: ScenePlan) {
        sceneGeneration++
        _scenePlan.value = newScene
        _activeShotIndex.value = 0
        _lockedSpots.value = emptyMap()
        _reviewsByShot.value = emptyMap()
        _lastTakeReview.value = null
        _recordingShotNumber.value = null
        activeRecordingShotNumber = null
        activeTakePosesByShot.clear()
        takeDepth.clear()
        takeMotion.clear()
        liveMotion.clear()
        lastTakeSnapshotByShot.clear()
        monitorsByShot.clear()
        rebuildAllMonitorsLocked()
        evaluateLatestPoseLocked()
    }

    private fun rebuildAllMonitorsLocked() {
        monitorsByShot.clear()
        val setup = _actorSetup.value ?: return
        val locked = _lockedSpots.value.keys
        _scenePlan.value.shots.filter { it.shotNumber in locked }
            .forEach { monitorsByShot[it.shotNumber] = ActionLineMonitor(setup = setup, activeShot = it) }
    }

    private fun rebuildMonitorForShotLocked(shot: ShotPlan) {
        val setup = _actorSetup.value ?: return
        monitorsByShot[shot.shotNumber] = ActionLineMonitor(setup = setup, activeShot = shot)
    }

    private fun evaluateLatestPoseLocked() {
        val pose = latestCameraPose
        val shotNumber = currentShotLocked().shotNumber
        _liveEvaluation.value = if (pose != null) {
            monitorsByShot[shotNumber]?.evaluate(pose)
        } else {
            null
        }
    }
}
