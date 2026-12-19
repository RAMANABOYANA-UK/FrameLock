package com.framelock.app

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import com.framelock.app.capture.CaptureActivity
import com.framelock.app.capture.CaptureQueue
import com.framelock.app.memory.RecreatePanel
import com.framelock.app.memory.copyReference
import com.framelock.core.model.FrameContext
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.VibrationEffect
import android.os.Vibrator
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.ScrollView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.framelock.app.ShootingSession.session
import com.framelock.app.ShootingSession.actors
import com.framelock.app.ShootingSession.coordinator
import com.framelock.app.ShootingSession.testActors
import com.framelock.app.ar.ActorPositions
import androidx.lifecycle.lifecycleScope
import com.framelock.app.ar.ArCorePoseSource
import com.framelock.app.ar.GyroRecorder
import com.framelock.app.ar.PoseSource
import com.framelock.app.ar.ReplayPoseSource
import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.LockResult
import com.framelock.core.continuity.MeasuredDistance
import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.app.ar.PreviewRenderer
import com.framelock.app.ar.ArCoreAnalysisSource
import com.framelock.app.vision.VisualAnalysisRuntime
import com.google.ar.core.LightEstimate
import com.framelock.app.ar.gl.FloorScene
import com.framelock.core.model.GuidanceLevel
import com.framelock.core.model.ShotType
import com.framelock.core.model.TakeReview
import com.framelock.core.model.RuleVerdict
import com.framelock.app.ShootingSession.mode
import android.widget.RadioGroup
import android.widget.RadioButton
import java.util.Locale

class ArActivity : ComponentActivity() {
    private val benchmark = com.framelock.app.vision.BenchmarkPanel(this)
    private val live = ArCorePoseSource()
    private val analysisSource = ArCoreAnalysisSource(VisualAnalysisRuntime.pipeline)
    private val gyro by lazy { GyroRecorder(this) { coordinator.onMotionSample(it) } }
    private var active: PoseSource? = null
    private val sourceKind get() = takeSource(cameraReady && active === live, active is ReplayPoseSource, testActors)
    private var sourceGeneration = 0L
    @Volatile private var arFrames = 0L
    private var replayButton: Button? = null
    private var library = emptyMap<String, ShotType>()
    private lateinit var shotPanel: ShotPanelView
    private val liveChecks = LiveShotPanel()
    private val practiceProgress = PracticeProgress()
    private var practiceComplete = false
    private var nextPracticeCheck = 0L
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var timer: TextView
    private lateinit var hint: TextView
    private val tick = object : Runnable {
        override fun run() {
            if (!recording) return
            val elapsed = SystemClock.elapsedRealtime() - ShootingSession.startedAt
            if (BuildConfig.DEBUG && elapsed >= 1000) logTake("recording")
            timer.text = "● REC   ${timerText(elapsed)}   ·   Motion data only"
            timer.postDelayed(this, 1000 - elapsed % 1000)
        }
    }
    private lateinit var setupPanel: LinearLayout
    private val capabilities = ArCapabilities()
    private lateinit var setupButton: Button
    private var reviewDialog: AlertDialog? = null
    private val recording get() = coordinator.recordingShotNumber.value != null
    private lateinit var actorText: TextView
    private var displayedActors: ActorPositions? = null
    private var nextActorDisplayMs = 0L
    private var nextLightMs = 0L
    private lateinit var content: FrameLayout
    private lateinit var status: TextView
    private var preview: GLSurfaceView? = null
    private var requested = false
    private var running = false
    private var nextDisplayMs = 0L
    private lateinit var masterButton: Button
    private lateinit var warningLabel: TextView
    private lateinit var capture: Button
    private lateinit var memory: RecreatePanel
    @Volatile private var recreate = false
    private lateinit var guideControls: LinearLayout
    private lateinit var guideHeader: LinearLayout
    private val waitForCapture = Runnable { startCamera() }
    private lateinit var miniMap: MiniMapView
    private val border = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT) }
    private var warning: LineWarning? = null
    private var crossing = CrossingFeedback()
    private var haptics = true
    private var currentPose: CameraPose? = null
    private var currentDepth: MeasuredDistance? = null
    private var cameraReady = false
    private val poseTimeout = Runnable {
        currentPose = null
        shotPanel.showLight(AmbientLight.UNAVAILABLE)
        status.text = "Waiting for camera pose…"
        updateWarning()
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) status.text = "Camera permission denied. Enable Camera in app settings, then return."
        else if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val entries = AssetShotLibrary.load(assets)
            library = entries.associateBy { it.id }
            val count = entries.size
            Log.i("FrameLock", "Shot library entries: $count")
            check(count == 71) { "Expected 71 entries, found $count" }
        } catch (e: Exception) {
            Toast.makeText(this, "Shot library error: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
        }
        if (savedInstanceState == null && intent.hasExtra("practiceShot") && !recording && library.isNotEmpty()) {
            ShootingSession.reset(library, SubjectMode.SINGLE)
            val index = coordinator.scenePlan.value.shots.indexOfFirst { it.shotTypeId == intent.getStringExtra("practiceShot") }
            if (index >= 0) coordinator.selectShot(index)
        }
        content = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        status = TextView(this).apply {
            background = FrameLockStyle.rounded(0xd90c1012.toInt(), 20f)
            setTextColor(android.graphics.Color.WHITE)
            typeface = Typeface.MONOSPACE
            textSize = 14f
            setPadding(32, 32, 32, 32)
            text = "Starting AR…"
        }
        content.foreground = border
        warningLabel = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.BLACK)
            setTypeface(null, Typeface.BOLD)
            textSize = 18f
            setPadding(0, 24, 0, 12)
        }
        val density = resources.displayMetrics.density
        val inset = (10 * density).toInt()
        val mapSize = (minOf(164f, resources.configuration.screenWidthDp * 0.40f) * density).toInt()
        miniMap = MiniMapView(this)
        val telemetry = LinearLayout(this).apply {
            addView(status, LinearLayout.LayoutParams(0, -2, 1f))
            addView(miniMap, LinearLayout.LayoutParams(mapSize, mapSize).apply {
                marginEnd = inset
                topMargin = inset
            })
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(this@ArActivity).apply {
                addView(warningLabel, LinearLayout.LayoutParams(0, -1, 1f))
                capture = Button(this@ArActivity).apply {
                    text = "Photo / Video  ›"
                    isAllCaps = false
                    background = FrameLockStyle.rounded(FrameLockStyle.blue, 18f)
                    setTextColor(android.graphics.Color.WHITE)
                    setOnClickListener {
                        if (!recording) startActivity(Intent(this@ArActivity, CaptureActivity::class.java))
                    }
                }
                addView(capture)
            })
            if (experience() == Experience.PRO) addView(telemetry)
            addView(Button(this@ArActivity).apply {
                text = "RECREATE"
                isAllCaps = false
                setOnClickListener {
                    if (!recording && cameraReady) enterRecreate()
                    else Toast.makeText(this@ArActivity, "Use Photo / Video for visual recreation when AR is unavailable.", Toast.LENGTH_SHORT).show()
                }
            })
        }
        guideHeader = header
        content.addView(header, FrameLayout.LayoutParams(-1, -2))
        setContentView(content)
        addActorControls()
        memory = RecreatePanel(this, ::exitRecreate)
        content.addView(memory.ghost, FrameLayout.LayoutParams(-1,-1))
        content.addView(memory.panel, FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        bindShot()
        if (testActors && !recording) stageReplay()
        updateWarning()
    }

    private fun bindShot() {
        crossing = CrossingFeedback()
        val shot = coordinator.currentShot()
        shotPanel.bind(shotPanelModel(shot, library[shot.shotTypeId]))
        liveChecks.clear()
        updateWarning()
        currentPose?.let(::evaluatePose)
    }

    private fun evaluatePose(pose: CameraPose) {
        val shot = coordinator.currentShot()
        if (library[shot.shotTypeId]?.guidanceLevel == GuidanceLevel.LIVE) {
            val lock = coordinator.lockedSpotForShot(shot.shotNumber)
            val results = liveChecks.evaluateScene(shot, coordinator.sceneSetup.value, lock, pose,
                coordinator.recentMotionSamples(), currentDepth)
            if (lock == null || pose.trackingState != TrackingState.TRACKING) shotPanel.clearChecks()
            else shotPanel.submit(results.map { row ->
                if (row.ruleId == "line" && row.verdict == RuleVerdict.FAIL && warning == LineWarning.AMBER)
                    row.copy(verdict = RuleVerdict.UNVERIFIED, reason = "Checking for a crossing beyond 2 cm for 150 ms.")
                else row
            })
        }
    }

    private fun showTimer() {
        timer.removeCallbacks(tick)
        timer.visibility = View.VISIBLE
        tick.run()
    }

    private fun logTake(event: String, snapshot: Int? = null) {
        if (!BuildConfig.DEBUG) return
        val counts = if (snapshot == null) coordinator.recordingCounts() else coordinator.snapshotCounts(snapshot)
        Log.i("FrameLock", "$event elapsedMs=${SystemClock.elapsedRealtime() - ShootingSession.startedAt} " +
            "shot=${snapshot ?: coordinator.recordingShotNumber.value} poses=${counts?.poses} " +
            "tracked=${counts?.tracked} gyro=${counts?.gyro} source=$sourceKind " +
            "gyroStatus=${gyro.registration} gyroEvents=${gyro.events} arFrames=$arFrames")
    }

    private fun startTake() {
        if (!start.isEnabled || recording) return
        when (sourceKind) {
            TakeSource.STAGED -> chooseReplay(record = true)
            TakeSource.LIVE, TakeSource.REPLAY -> beginTake()
            TakeSource.NONE -> return
        }
    }

    private fun beginTake() {
        if (recording) return
        ShootingSession.startedAt = SystemClock.elapsedRealtime()
        val started = coordinator.startTakeRecording()
        if (!started) {
            logTake("startTakeRecording rejected")
            Toast.makeText(this, "Cannot start. Check actors and lock the shot.", Toast.LENGTH_SHORT).show()
            updateWarning()
            return
        }
        gyro.setActive(needsGyro(sourceKind, recording = true, liveShot = false), retry = true)
        logTake("startTakeRecording")
        ShootingSession.timeline = TakeTimeline()
        practiceProgress.reset()
        practiceComplete = false
        nextPracticeCheck = 0L
        setupPanel.visibility = View.GONE
        showTimer()
        updateWarning()
    }

    private fun stopTake(reason: String) {
        if (!recording) return
        logTake("stopTakeAndAnalyze reason=$reason")
        if (active is ReplayPoseSource) {
            replayButton?.text = "Replay"
            switchSource(null)
        }
        val review = coordinator.stopTakeAndAnalyze(emptyList())
        timer.removeCallbacks(tick)
        timer.visibility = View.GONE
        updateWarning()
        if (review != null) {
            logTake("stopTakeAndAnalyze snapshot", review.shotNumber)
            showReview(review)
        }
    }

    private fun showReview(review: TakeReview) {
        ShootingSession.review = review
        gyro.setActive(false)
        coordinator.clearLiveMotion()
        reviewDialog = reviewDialog(review, retake = {
            ShootingSession.review = null
            updateWarning()
            if (testActors) stageReplay()
        }, keep = {
            coordinator.keepLatestTakeAsIntentional(review.shotNumber)?.also { ShootingSession.review = it }
        }).also { it.show() }
    }

    private fun updateWarning() {
        val tracking = currentPose?.trackingState
        val locked = coordinator.lockedSpotForShot(coordinator.currentShot().shotNumber) != null
        val replay = active is ReplayPoseSource
        val buttons = takeButtons(coordinator.activeShotIndex.value, coordinator.scenePlan.value.shots.size,
            locked, tracking, recording, replay)
        val message = if (experience() == Experience.PRO) takeHint(locked, tracking, recording, replay) else when {
            tracking != TrackingState.TRACKING -> "Point at a well-lit area and move slowly."
            recording && practiceComplete -> "Movement complete. Stop when ready."
            recording -> library[coordinator.currentShot().shotTypeId]?.let(::recipe)?.movement.orEmpty()
            !locked -> "Mark your subject, then confirm the starting position."
            else -> "Ready to practice. Tap Start."
        }
        if (hint.text != message) hint.text = message
        hint.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
        start.isEnabled = buttons.start && sourceKind != TakeSource.NONE && currentPose != null
        stop.isEnabled = buttons.stop
        setupButton.isEnabled = buttons.reset
        capture.isEnabled = !recording
        shotPanel.buttons(buttons)
        replayButton?.isEnabled = active is ReplayPoseSource || (testActors && !recording)
        masterButton.isEnabled = !recording && tracking == TrackingState.TRACKING && mode.ready(coordinator.sceneSetup.value)
        if (!locked || tracking != TrackingState.TRACKING) shotPanel.clearChecks()
        val entry = library[coordinator.currentShot().shotTypeId]
        gyro.setActive(ShootingSession.review == null &&
            needsGyro(sourceKind, recording, entry?.guidanceLevel == GuidanceLevel.LIVE))
        val evaluation = coordinator.liveEvaluation.value.takeIf { entry?.guidanceLevel == GuidanceLevel.LIVE && locked }
        val next = crossing.update(lineWarning(evaluation?.state, tracking),
            currentPose?.timestampMs, evaluation?.signedDistanceMeters)
        miniMap.update(actors.positions, currentPose, evaluation?.legalSide, next, mode == SubjectMode.SINGLE)
        val label = if (experience() == Experience.PRO) { if (mode == SubjectMode.SINGLE) "Single subject · No action line" else next.label } else if (tracking != TrackingState.TRACKING) "Finding the scene" else if (mode == SubjectMode.SINGLE) "Practice your shot" else when(next) { LineWarning.RED -> "Return to the original side"; LineWarning.AMBER -> "Stay on this side"; LineWarning.GREEN -> "Good shooting side"; else -> "Choose a starting position" }
        if (warningLabel.text != label) warningLabel.text = label
        if (warning == next) return
        warning = next
        border.setStroke((6 * resources.displayMetrics.density).toInt(), next.color)
        warningLabel.setBackgroundColor(next.color)
        if (haptics && crossing.vibrate) {
            getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createOneShot(65L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun addActorControls() {
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = FrameLockStyle.rounded(0xd90c1012.toInt(), 20f)
            val inset = (6 * resources.displayMetrics.density).toInt()
            setPadding(inset, 0, inset, inset)
        }
        guideControls = controls
        shotPanel = ShotPanelView(this) { delta ->
            if (coordinator.selectShot(coordinator.activeShotIndex.value + delta)) bindShot()
        }
        controls.addView(shotPanel)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setupPanel = panel
        if (coordinator.lockedSpots.value.isNotEmpty()) panel.visibility = View.GONE
        // Bound setup on short displays so the camera, timer and take buttons remain accessible.
        val setupScroll = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val limit = (resources.configuration.screenHeightDp * resources.displayMetrics.density * 0.26f).toInt()
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
            }
        }
        setupScroll.addView(panel)
        controls.addView(setupScroll)
        actorText = TextView(this).apply {
            setTextColor(android.graphics.Color.WHITE)
            setPadding(24, 8, 24, 4)
            textSize = 15f
        }
        panel.addView(actorText)
        val heights = LinearLayout(this)
        val actions = LinearLayout(this)
        masterButton = Button(this).apply {
            text = "Lock from master"
            isAllCaps = false
            setOnClickListener {
                when (coordinator.lockAllFromMaster()) {
                    is LockResult.Locked, is LockResult.LockedWithoutAxis -> {
                        setupPanel.visibility = View.GONE
                        currentPose?.let(::evaluatePose)
                        updateWarning()
                    }
                    LockResult.TooCloseToLine -> Toast.makeText(
                        this@ArActivity, "Move more than 25 cm from the line.", Toast.LENGTH_SHORT
                    ).show()
                    else -> Toast.makeText(this@ArActivity, "Check actors and tracking.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        panel.addView(masterButton)
        panel.addView(heights)
        controls.addView(actions)
        content.addView(controls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        fun heightToggle(actor: String) = ToggleButton(this).apply {
            textOn = "$actor · Standing"
            textOff = "$actor · Sitting"
            isAllCaps = false
            isChecked = true
            heights.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val heightA = heightToggle("A").apply {
            isChecked = ShootingSession.standingA
            setOnCheckedChangeListener { _, value -> ShootingSession.standingA = value }
        }
        val heightB = heightToggle("B").apply {
            isChecked = ShootingSession.standingB
            setOnCheckedChangeListener { _, value -> ShootingSession.standingB = value }
        }
        fun action(label: String, row: LinearLayout = actions, click: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
            row.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        val setupActions = LinearLayout(this)
        panel.addView(setupActions, 1)
        var testButton: Button? = null
        fun showMode() {
            val single = mode == SubjectMode.SINGLE
            heightB.visibility = if (single) View.GONE else View.VISIBLE
            heightA.textOn = if (single) "Subject · Standing" else "A · Standing"
            heightA.textOff = if (single) "Subject · Sitting" else "A · Sitting"
            heightA.text = if (heightA.isChecked) heightA.textOn else heightA.textOff
            testButton?.text = if (single) "Test subject" else "Test actors"
            masterButton.text = if (experience() != Experience.PRO) "Confirm starting position" else if (single) "Lock camera position" else "Lock from master"
            displayedActors = null
        }
        fun resetSetup(next: SubjectMode) {
            replayButton?.text = "Replay"
            ShootingSession.reset(library, next)
            switchSource(if (cameraReady) live else null)
            bindShot()
            status.text = "Waiting for camera pose…"
            heightA.isChecked = true
            heightB.isChecked = true
            showMode()
            displayActors()
        }
        if (BuildConfig.DEBUG && experience() == Experience.PRO) {
            testButton = action("Test actors", setupActions) {
                testActors = true
                replayButton?.text = "Replay"
                switchSource(null)
                actors.placeTestActors()
                displayActors()
                stageReplay()
            }
        }
        action("Reset", setupActions) { resetSetup(mode) }
        panel.addView(android.widget.CheckBox(this).apply {
            text = "Vibrate on sustained crossing"
            isChecked = haptics
            setOnCheckedChangeListener { _, checked -> haptics = checked }
        })
        if (experience() == Experience.PRO) capabilities.attach(panel)
        if (experience() == Experience.PRO) panel.addView(Button(this).apply {
            text = "Eyeline benchmark"
            isAllCaps = false
            setOnClickListener { if (!recording) benchmark.show() }
        })
        val modes = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        for (choice in SubjectMode.values()) {
            val option = RadioButton(this).apply {
                id = View.generateViewId()
                text = choice.title
                textSize = 13f
                isChecked = choice == mode
                isEnabled = choice == SubjectMode.DIALOGUE || library.isNotEmpty()
                tag = choice
                setOnClickListener {
                    if (mode == choice || recording) return@setOnClickListener
                    if (actors.positions.a == null && coordinator.reviewsByShot.value.isEmpty()) {
                        resetSetup(choice)
                    } else {
                        modes.check(modes.findViewWithTag<RadioButton>(mode).id)
                        val selected = id
                        AlertDialog.Builder(this@ArActivity)
                            .setTitle("Switch to ${choice.title}?")
                            .setMessage("This clears the current marks, locks and in-memory take reviews.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Switch") { _, _ ->
                                modes.check(selected)
                                resetSetup(choice)
                            }.show()
                    }
                }
            }
            modes.addView(option, RadioGroup.LayoutParams(0, -2, 1f))
        }
        panel.addView(modes, 0)
        showMode()
        setupButton = action("Setup") {
            panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        if (BuildConfig.DEBUG && experience() == Experience.PRO) replayButton = action("Replay") {
            if (active is ReplayPoseSource) finishReplay("Replay stopped") else chooseReplay()
        }
        hint = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(LineWarning.GREY.color)
        }
        controls.addView(hint)
        timer = TextView(this).apply {
            setTypeface(null, Typeface.BOLD)
            setTextColor(LineWarning.RED.color)
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        controls.addView(timer)
        val takes = LinearLayout(this)
        controls.addView(takes)
        start = action("Start take", takes, ::startTake)
        stop = action("Stop take", takes) { if (stop.isEnabled) stopTake("button") }
        displayActors()
    }

    private fun displayActors() {
        val positions = actors.positions
        if (positions == displayedActors) return
        displayedActors = positions
        updateWarning()
        actorText.text = if (experience() == Experience.PRO) mode.placement(positions) else when {
            positions.a == null -> "Tap the floor where your first subject will stand."
            mode == SubjectMode.DIALOGUE && positions.b == null -> "Tap where the second person will stand."
            else -> "Subjects placed. Confirm your starting position."
        }
    }

    private fun switchSource(source: PoseSource?, recordReplay: Boolean = false) {
        val generation = ++sourceGeneration
        var startWithFirstReplayPose = recordReplay
        active?.stop()
        shotPanel.showLight(AmbientLight.UNAVAILABLE)
        gyro.setActive(false)
        coordinator.clearLiveMotion()
        content.removeCallbacks(poseTimeout)
        active = source
        if (BuildConfig.DEBUG && recording) logTake("source changed")
        currentPose = null
        currentDepth = null
        liveChecks.clear()
        updateWarning()
        nextDisplayMs = 0L
        source?.start { pose ->
            val depth = if (source === live) live.depth else null
            val receivedNs = SystemClock.elapsedRealtimeNanos()
            runOnUiThread {
                if (active === source && generation == sourceGeneration) {
                    if (source is ReplayPoseSource && startWithFirstReplayPose) {
                        startWithFirstReplayPose = false
                        beginTake()
                    }
                    if (source === live) gyro.align(pose.timestampMs, receivedNs)
                    acceptPose(pose, if (source === live) "" else "Replay · ", depth)
                }
            }
        }
    }

    private fun acceptPose(pose: CameraPose, prefix: String, depth: MeasuredDistance? = null) {
        currentPose = pose
        if (recording) {
            practiceProgress.sample(pose)
            if (!practiceComplete && pose.timestampMs >= nextPracticeCheck) {
                nextPracticeCheck = pose.timestampMs + 500
                practiceComplete = practiceProgress.complete(coordinator.currentShot(), coordinator.sceneSetup.value)
            }
        }
        currentDepth = depth
        coordinator.onCameraPose(pose, depth)
        updateWarning()
        if (recording) ShootingSession.timeline.sample(pose, warning)
        evaluatePose(pose)
        if (active === live) {
            content.removeCallbacks(poseTimeout)
            content.postDelayed(poseTimeout, 1000L)
        }
        val now = SystemClock.elapsedRealtime()
        if (now >= nextDisplayMs) {
            nextDisplayMs = now + 100
            status.text = String.format(
                Locale.US, "%s%s\nx %.3f m\nz %.3f m\nyaw %+.3f rad",
                prefix, pose.trackingState, pose.x, pose.z, pose.yawRad
            )
        }
    }

    private fun stageReplay() {
        val first = assets.open("table_walk_good.csv").bufferedReader().use(::parsePoseCsv).first()
        acceptPose(first, "Replay ready · ")
    }

    private fun chooseReplay(record: Boolean = false) {
        AlertDialog.Builder(this).setTitle("Replay poses")
            .setItems(arrayOf("Good walk", "Crossing walk")) { _, index ->
                startReplay(if (index == 0) "table_walk_good.csv" else "table_walk_cross.csv", record)
            }.show()
    }

    private fun startReplay(file: String, record: Boolean) {
        replayButton?.text = "Stop replay"
        switchSource(ReplayPoseSource(
            lifecycleScope,
            openCsv = { assets.open(file).bufferedReader() },
            onFinished = ::finishReplay
        ), recordReplay = record)
    }

    private fun finishReplay(message: String) {
        replayButton?.text = "Replay"
        status.text = message
        if (recording) stopTake("replay") else {
            switchSource(if (cameraReady && !testActors) live else null)
            if (testActors) stageReplay()
        }
    }

    override fun onResume() {
        super.onResume()
        VisualAnalysisRuntime.pipeline.start()
        if (recording) showTimer()
        if (reviewDialog?.isShowing != true) ShootingSession.review?.let(::showReview)
        if (testActors && !recording && currentPose == null) stageReplay()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else if (!requested) {
            requested = true
            permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        if (running || isFinishing || isDestroyed) return
        if (CaptureQueue.busy) {
            status.text = "Closing capture camera…"
            content.removeCallbacks(waitForCapture)
            content.postDelayed(waitForCapture, 100)
            return
        }
        try {
            if (!session.resume(this, capabilities::refresh)) {
                status.text = "Waiting for Google Play Services for AR…"
                return
            }
            running = true
            cameraReady = true
            if (active == null && !testActors) switchSource(live)
            val view = preview
            if (view != null) {
                view.onResume()
                return
            }
            val surface = GLSurfaceView(this)
            surface.setOnTouchListener { _, event ->
                if (!recreate && event.actionMasked == MotionEvent.ACTION_UP) actors.tap(event.x, event.y)
                true
            }
            surface.setEGLContextClientVersion(2)
            surface.setRenderer(PreviewRenderer(
                session,
                rotation = { surface.display?.rotation ?: 0 },
                onFrame = { frame ->
                    if (BuildConfig.DEBUG) arFrames++
                    if (recreate) memory.trackingEpoch(session.frameMemorySessionId)
                    if (active === live && !recreate) {
                        session.activeSession?.let {
                            analysisSource.onFrame(frame, it, surface.display?.rotation ?: 0,
                                session.sensorOrientationDegrees)
                        }
                    }
                    if (recreate) memory.offer {
                        val shot = coordinator.currentShot()
                        val scene = coordinator.scenePlan.value
                        frame.copyReference(session.frameMemorySessionId, session.frameMemoryCameraId, surface.width, surface.height,
                            FrameContext(scene.sceneId, shot.shotNumber, shot.shotTypeId, coordinator.sceneSetup.value,
                                shot.legalSide.takeIf { coordinator.lockedSpotForShot(shot.shotNumber) != null },
                                coordinator.reviewsForShot(shot.shotNumber).size.takeIf { it > 0 }).takeUnless { testActors })
                    }
                    val hint = actors.onFrame(frame)
                    live.onFrame(frame, session.depthEnabled)
                    val now = SystemClock.elapsedRealtime()
                    if (now >= nextLightMs) {
                        nextLightMs = now + 200
                        val estimate = frame.lightEstimate
                        val light = ambientLight(if (estimate.state == LightEstimate.State.VALID)
                            estimate.pixelIntensity else null)
                        runOnUiThread {
                            if (active === live && !testActors) shotPanel.showLight(light)
                        }
                    }
                    if (hint != null || now >= nextActorDisplayMs) {
                        nextActorDisplayMs = now + 100
                        runOnUiThread {
                            displayActors()
                            if (hint != null) Toast.makeText(this, hint, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onError = { runOnUiThread { showError(it) } },
                floorScene = {
                    actors.floorAnchors?.takeUnless { recreate }?.let { anchors ->
                        val shot = coordinator.currentShot()
                        val target = coordinator.lockedSpotForShot(shot.shotNumber)
                        FloorScene(anchors, target, if (target != null) shot.legalSide else null)
                    }
                }
            ))
            preview = surface
            content.addView(surface, 0)
        } catch (e: Exception) {
            showError(e)
        }
    }

    private fun showError(error: Exception) {
        Log.e("ArActivity", "AR camera failed", error)
        cameraReady = false
        if (active === live) switchSource(null)
        if (testActors || active is ReplayPoseSource) return
        status.text = "AR unavailable (${error.javaClass.simpleName}). Use Photo / Video for clean capture."
    }

    override fun onPause() {
        VisualAnalysisRuntime.pipeline.stop()
        if (recreate) exitRecreate()
        content.removeCallbacks(waitForCapture)
        if (recording) logTake("onPause retaining take")
        timer.removeCallbacks(tick)
        cameraReady = false
        gyro.setActive(false)
        switchSource(null)
        replayButton?.text = "Replay"
        if (running) {
            running = false
            preview?.onPause()
            session.pause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        memory.close()
        timer.removeCallbacks(tick)
        reviewDialog?.dismiss()
        // onPause releases the camera. Only explicit Reset discards process-owned marks.
        content.removeCallbacks(poseTimeout)
        super.onDestroy()
    }

    private fun enterRecreate() {
        recreate = true
        guideHeader.visibility = View.GONE
        guideControls.visibility = View.GONE
        content.foreground = null
        memory.show()
    }

    private fun exitRecreate() {
        recreate = false
        memory.hide()
        guideHeader.visibility = View.VISIBLE
        guideControls.visibility = View.VISIBLE
        content.foreground = border
    }
}



