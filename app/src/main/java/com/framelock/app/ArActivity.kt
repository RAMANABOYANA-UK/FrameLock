package com.framelock.app

import android.Manifest
import android.app.AlertDialog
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
import com.framelock.app.ar.PoseSource
import com.framelock.app.ar.ReplayPoseSource
import com.framelock.app.ar.parsePoseCsv
import com.framelock.core.continuity.LockResult
import com.framelock.core.model.CameraPose
import com.framelock.core.model.TrackingState
import com.framelock.app.ar.PreviewRenderer
import com.framelock.core.model.GuidanceLevel
import com.framelock.core.model.ShotType
import com.framelock.core.model.TakeReview
import com.framelock.core.model.Vec2
import java.util.Locale

class ArActivity : ComponentActivity() {
    private val live = ArCorePoseSource()
    private var active: PoseSource? = null
    private var replayButton: Button? = null
    private var library = emptyMap<String, ShotType>()
    private lateinit var shotPanel: ShotPanelView
    private val liveChecks = LiveShotPanel()
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var timer: TextView
    private lateinit var hint: TextView
    private val tick = object : Runnable {
        override fun run() {
            if (!recording) return
            val elapsed = SystemClock.elapsedRealtime() - ShootingSession.startedAt
            timer.text = "● REC   ${timerText(elapsed)}   ·   Poses only"
            timer.postDelayed(this, 1000 - elapsed % 1000)
        }
    }
    private lateinit var setupPanel: LinearLayout
    private lateinit var setupButton: Button
    private var reviewDialog: AlertDialog? = null
    private val recording get() = coordinator.recordingShotNumber.value != null
    private lateinit var actorText: TextView
    private var displayedActors: ActorPositions? = null
    private var nextActorDisplayMs = 0L
    private lateinit var content: FrameLayout
    private lateinit var status: TextView
    private var preview: GLSurfaceView? = null
    private var requested = false
    private var running = false
    private var nextDisplayMs = 0L
    private lateinit var masterButton: Button
    private lateinit var warningLabel: TextView
    private lateinit var miniMap: MiniMapView
    private val border = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT) }
    private var warning: LineWarning? = null
    private var currentPose: CameraPose? = null
    private var cameraReady = false
    private val poseTimeout = Runnable {
        currentPose = null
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
        content = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        status = TextView(this).apply {
            setBackgroundColor(0xB0000000.toInt())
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
            addView(warningLabel)
            addView(telemetry)
        }
        content.addView(header, FrameLayout.LayoutParams(-1, -2))
        setContentView(content)
        addActorControls()
        bindShot()
        if (testActors && !recording) stageReplay()
        if (recording) showTimer()
        updateWarning()
    }

    private fun bindShot() {
        val shot = coordinator.currentShot()
        shotPanel.bind(shotPanelModel(shot, library[shot.shotTypeId]))
        liveChecks.clear()
        currentPose?.let(::evaluatePose)
        updateWarning()
    }

    private fun evaluatePose(pose: CameraPose) {
        val shot = coordinator.currentShot()
        if (library[shot.shotTypeId]?.guidanceLevel == GuidanceLevel.LIVE) {
            val lock = coordinator.lockedSpotForShot(shot.shotNumber)
            val results = liveChecks.evaluate(shot, coordinator.actorSetup.value, lock, pose)
            if (lock == null || pose.trackingState != TrackingState.TRACKING) shotPanel.clearChecks()
            else shotPanel.submit(results)
        }
    }

    private fun showTimer() {
        timer.removeCallbacks(tick)
        timer.visibility = View.VISIBLE
        tick.run()
    }

    private fun startTake() {
        if (!start.isEnabled || recording) return
        if (!coordinator.startTakeRecording()) {
            Toast.makeText(this, "Cannot start. Check actors and lock the shot.", Toast.LENGTH_SHORT).show()
            updateWarning()
            return
        }
        ShootingSession.startedAt = SystemClock.elapsedRealtime()
        ShootingSession.replayUsed = active is ReplayPoseSource
        setupPanel.visibility = View.GONE
        showTimer()
        updateWarning()
    }

    private fun stopTake(show: Boolean = true) {
        if (!recording) return
        if (active is ReplayPoseSource) {
            replayButton?.text = "Replay"
            switchSource(null)
        }
        val review = coordinator.stopTakeAndAnalyze(emptyList())
        timer.removeCallbacks(tick)
        timer.visibility = View.GONE
        updateWarning()
        if (review != null) {
            ShootingSession.review = review
            if (show) showReview(review)
        }
    }

    private fun showReview(review: TakeReview) {
        ShootingSession.review = review
        reviewDialog = reviewDialog(review, retake = {
            ShootingSession.review = null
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
        val message = takeHint(locked, tracking, recording, replay)
        if (hint.text != message) hint.text = message
        hint.visibility = if (message.isEmpty()) View.GONE else View.VISIBLE
        start.isEnabled = buttons.start
        stop.isEnabled = buttons.stop
        setupButton.isEnabled = buttons.reset
        shotPanel.buttons(buttons)
        replayButton?.isEnabled = active is ReplayPoseSource || (testActors && (!recording || !ShootingSession.replayUsed))
        masterButton.isEnabled = !recording && tracking == TrackingState.TRACKING && coordinator.actorSetup.value != null
        if (!locked || tracking != TrackingState.TRACKING) shotPanel.clearChecks()
        val entry = library[coordinator.currentShot().shotTypeId]
        val evaluation = coordinator.liveEvaluation.value.takeIf { entry?.guidanceLevel == GuidanceLevel.LIVE && locked }
        val next = lineWarning(evaluation?.state, tracking)
        miniMap.update(actors.positions, currentPose, evaluation?.legalSide, next)
        if (warning == next) return
        warning = next
        border.setStroke((6 * resources.displayMetrics.density).toInt(), next.color)
        warningLabel.setBackgroundColor(next.color)
        warningLabel.text = next.label
        if (next == LineWarning.RED) {
            getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createOneShot(160L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun addActorControls() {
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xB0000000.toInt())
            val inset = (6 * resources.displayMetrics.density).toInt()
            setPadding(inset, 0, inset, inset)
        }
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
            setPadding(24, 12, 24, 8)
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
                    is LockResult.Locked -> {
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
        action("Reset", setupActions) {
            replayButton?.text = "Replay"
            ShootingSession.reset()
            switchSource(if (cameraReady) live else null)
            bindShot()
            status.text = "Waiting for camera pose…"
            heightA.isChecked = true
            heightB.isChecked = true
            displayActors()
        }
        if (BuildConfig.DEBUG) {
            action("Test actors", setupActions) {
                testActors = true
                replayButton?.text = "Replay"
                switchSource(null)
                actors.placeTestActors()
                displayActors()
                stageReplay()
            }
        }
        setupButton = action("Setup") {
            panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        if (BuildConfig.DEBUG) replayButton = action("Replay") {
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
        stop = action("Stop take", takes) { stopTake() }
        displayActors()
    }

    private fun displayActors() {
        val positions = actors.positions
        if (positions == displayedActors) return
        displayedActors = positions
        updateWarning()
        fun label(name: String, point: Vec2?) = if (point == null) "Actor $name · not placed"
            else String.format(Locale.US, "Actor %s   x %.2f m   z %.2f m", name, point.x, point.z)
        val hint = when {
            positions.a == null -> "\nTap the floor to place Actor A"
            positions.b == null -> "\nTap the floor to place Actor B"
            else -> ""
        }
        actorText.text = label("A", positions.a) + "\n" + label("B", positions.b) + hint
    }

    private fun switchSource(source: PoseSource?) {
        active?.stop()
        content.removeCallbacks(poseTimeout)
        active = source
        currentPose = null
        liveChecks.clear()
        updateWarning()
        nextDisplayMs = 0L
        source?.start { pose ->
            runOnUiThread {
                if (active === source) acceptPose(pose, if (source === live) "" else "Replay · ")
            }
        }
    }

    private fun acceptPose(pose: CameraPose, prefix: String) {
        currentPose = pose
        coordinator.onCameraPose(pose)
        evaluatePose(pose)
        updateWarning()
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

    private fun chooseReplay() {
        AlertDialog.Builder(this).setTitle("Replay poses")
            .setItems(arrayOf("Good walk", "Crossing walk")) { _, index ->
                startReplay(if (index == 0) "table_walk_good.csv" else "table_walk_cross.csv")
            }.show()
    }

    private fun startReplay(file: String) {
        if (recording) ShootingSession.replayUsed = true
        replayButton?.text = "Stop replay"
        switchSource(ReplayPoseSource(
            lifecycleScope,
            openCsv = { assets.open(file).bufferedReader() },
            onFinished = ::finishReplay
        ))
    }

    private fun finishReplay(message: String) {
        replayButton?.text = "Replay"
        status.text = message
        switchSource(if (cameraReady && !testActors) live else null)
        if (recording) stopTake() else if (testActors) stageReplay()
    }

    override fun onResume() {
        super.onResume()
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
        if (running) return
        try {
            if (!session.resume(this)) {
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
                if (event.actionMasked == MotionEvent.ACTION_UP) actors.tap(event.x, event.y)
                true
            }
            surface.setEGLContextClientVersion(2)
            surface.setRenderer(PreviewRenderer(
                session,
                rotation = { surface.display?.rotation ?: 0 },
                onFrame = { frame ->
                    val hint = actors.onFrame(frame)
                    live.onFrame(frame)
                    val now = SystemClock.elapsedRealtime()
                    if (hint != null || now >= nextActorDisplayMs) {
                        nextActorDisplayMs = now + 100
                        runOnUiThread {
                            displayActors()
                            if (hint != null) Toast.makeText(this, hint, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onError = { runOnUiThread { showError(it) } }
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
        status.text = "AR unavailable (${error.javaClass.simpleName}). Check Google Play Services for AR and reopen the app."
    }

    override fun onPause() {
        // Do not bridge an unknown interval with a continuous pose log.
        if (recording) stopTake(show = false)
        cameraReady = false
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
        timer.removeCallbacks(tick)
        reviewDialog?.dismiss()
        // onPause releases the camera. Only explicit Reset discards process-owned marks.
        content.removeCallbacks(poseTimeout)
        super.onDestroy()
    }
}
