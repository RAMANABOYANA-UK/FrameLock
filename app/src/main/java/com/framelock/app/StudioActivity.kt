package com.framelock.app

import androidx.core.net.toUri
import androidx.core.content.edit
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import com.framelock.core.model.FrameVisionObservation
import kotlinx.coroutines.isActive
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.framelock.app.ar.ActorPlacement
import com.framelock.app.ar.ArCorePoseSource
import com.framelock.app.ar.ArSession
import com.framelock.app.ar.PreviewRenderer
import com.framelock.app.ar.ReplayPoseSource
import com.framelock.app.ar.parsePoseCsv
import com.framelock.app.ui.Studio
import com.framelock.app.ui.cameraFrost
import com.framelock.app.ui.samplePreview
import com.framelock.app.vision.MediaPipeEyelineAnalyzer
import com.framelock.core.model.SubjectFocus
import com.framelock.core.model.CameraPose
import com.framelock.core.model.ScenePlan
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.google.ar.core.ArCoreApk
import com.framelock.app.ar.ArAvailability
import com.framelock.app.ar.checkArAvailability
import com.framelock.app.capture.CameraDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

internal enum class CameraStatus { STARTING, READY, DENIED, INSTALLING, UNAVAILABLE, ERROR }

class StudioActivity : ComponentActivity() {
    private val ar = ArSession()
    private val stream = ArCorePoseSource()
    private val live = ShotSession(rehearsal = false)
    private val demo = ShotSession(rehearsal = true)
    private val actors = ActorPlacement {}.apply { allowEstimates = false }
    private var session by mutableStateOf(demo)
    private var status by mutableStateOf(CameraStatus.STARTING)
    private var availability by mutableStateOf(ArAvailability.UNKNOWN)
    private var installInProgress by mutableStateOf(false)
    private var availabilityJob: Job? = null
    private var hint by mutableStateOf<String?>(null)
    private lateinit var walk: List<CameraPose>
    private lateinit var content: FrameLayout
    private var replay: ReplayPoseSource? = null
    private var checkFaces by mutableStateOf(false)
    private var sampling: Job? = null
    private val samples = mutableListOf<FrameVisionObservation>()
    private var floorReady by mutableStateOf(false)
    private var lastProbe = 0L
    private var faceTip by mutableStateOf<String?>(null)
    private var surface: GLSurfaceView? = null
    private var running = false
    private var permissionRequested = false
    private val timeout = Runnable { live.loseTracking() }
    private val clearHint = Runnable { hint = null }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) status = CameraStatus.DENIED
        else if (lifecycle.currentState == Lifecycle.State.RESUMED && session === live) startCamera()
    }

    private val archive by lazy { TakeArchive(java.io.File(filesDir, "take-history")) }
    private fun saveReview(take: Take) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { archive.save(take) }.isSuccess }
            if (!ok) showHint("Couldn’t save this review. Check phone storage.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installInProgress = savedInstanceState?.getBoolean("arInstallPending") == true
        enableEdgeToEdge()
        content = FrameLayout(this)
        setContentView(content)
        walk = assets.open("table_walk.csv").bufferedReader().use(::parsePoseCsv)
        val marks = ActorPlacement {}.apply { placeTestActors() }
        demo.place(marks.positions)
        demo.onPose(walk.first())
        demo.lock(all = true)
        (getPreferences(MODE_PRIVATE).getString("plan", null)
            ?: getSharedPreferences("ArActivity", MODE_PRIVATE).getString("plan", null))?.let { stored ->
            runCatching { restorePlan(Json.decodeFromString<ScenePlan>(stored)) }
                .onFailure { Log.w(TAG, "Invalid saved plan", it) }
        }
        content.addView(ComposeView(this).apply {
            setContent {
                Studio(
                    session = session, archive = archive, saveReview = ::saveReview,
                    camera = status, floorReady = floorReady,
                    availability = availability, installInProgress = installInProgress,
                    onInstallAr = ::installArServices,
                    frost = if (session === live && status == CameraStatus.READY) {
                        surface?.let { cameraFrost(it) }
                    } else null,
                    hint = hint,
                    onMode = ::changeMode,
                    checkFaces = checkFaces, faceTip = faceTip,
                    onCheckFaces = { checkFaces = it },
                    onPlan = { plan ->
                        getPreferences(MODE_PRIVATE).edit { putString("plan", Json.encodeToString(plan)) }
                        restorePlan(plan)
                    },
                    onRetry = ::retryCamera,
                    onCapture = ::openCapture,
                    onPlace = { x, y -> if (running) actors.tap(x, y) },
                    onReset = {
                        actors.reset()
                        live.reset()
                    },
                    onTake = ::toggleTake,
                    onHint = ::showHint,
                    onCross = ::vibrate
                )
            }
        })
    }

    private fun restorePlan(plan: ScenePlan) {
        actors.reset()
        demo.openPlan(plan)
        live.openPlan(plan)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    private fun vibrate() {
        getSystemService(Vibrator::class.java)?.vibrate(
            VibrationEffect.createOneShot(150L, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    }

    private fun showHint(message: String) {
        hint = message
        content.removeCallbacks(clearHint)
        content.postDelayed(clearHint, 3300L)
    }

    private fun changeMode(rehearsal: Boolean) {
        if (session.rehearsal == rehearsal || !session.state.value.idle) return
        hint = null
        if (rehearsal) {
            stopCamera()
            session = demo
        } else {
            if (!availability.canOpen) {
                showHint(availability.reason)
                refreshArAvailability()
                return
            }
            session = live
            checkCamera()
        }
    }

    private fun openCapture(shot: com.framelock.core.model.ShotPlan) {
        val target = session
        if (target.state.value.busy || (target === live && target.state.value.recording)) return
        val intent = Intent(this, com.framelock.app.capture.CaptureActivity::class.java)
            .putExtra("coachShot", captureGuideId(shot))
            .putExtra("shotTitle", shot.title)
            .putExtra(com.framelock.app.capture.CaptureSceneContext.EXTRA, target.captureContext(shot.shotNumber)?.encode())
        fun launch() {
            if (!foreground || isFinishing) return
            stopCamera()
            startActivity(intent)
        }
        if (target.state.value.recording) finishTake(target, ::launch) else launch()
    }

    private fun toggleTake(safeRoute: Boolean) {
        val target = session
        if (target.state.value.recording) {
            finishTake(target)
            return
        }
        val path = when {
            target === live -> null
            safeRoute -> safeReturnPath(walk)
            else -> walk
        }
        val duration = path?.let { it.last().timestampMs - it.first().timestampMs } ?: 0L
        if (!target.start(duration)) {
            showHint("Lock the shot with tracking active first.")
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (target === live && checkFaces && live.state.value.shot.subject != SubjectFocus.BOTH) {
            surface?.let(::collectFrames)
        }
        if (path != null) {
            replay = ReplayPoseSource(lifecycleScope, path) { finishTake(demo) }.also {
                it.start(demo::onPose)
            }
        }
    }

    private fun collectFrames(view: GLSurfaceView) {
        val start = SystemClock.elapsedRealtime()
        val handler = Handler(Looper.getMainLooper())
        val shot = live.state.value.shot
        faceTip = "Looking for one face…"
        sampling = lifecycleScope.launch {
            try {
                withContext(Dispatchers.Default) {
                    val analyzer = MediaPipeEyelineAnalyzer(applicationContext)
                    val detector = analyzer.createLandmarker()
                    try {
                        while (isActive) {
                            val observation = withContext(Dispatchers.Main.immediate) capture@{
                                val surface = view.holder.surface
                                val scale = maxOf(view.width, view.height, 640) / 640f
                                val w = (view.width / scale).toInt()
                                val h = (view.height / scale).toInt()
                                if (!surface.isValid || w < 1 || h < 1 || !live.state.value.ready) {
                                    faceTip = "Waiting for tracking"
                                    return@capture null
                                }
                                withContext(Dispatchers.Default) {
                                    val frame = samplePreview(surface, w, h, handler)
                                    frame?.let {
                                        try {
                                            analyzer.observe(detector, SystemClock.elapsedRealtime() - start, it)
                                        } finally {
                                            it.recycle()
                                        }
                                    }
                                }
                            }
                            withContext(Dispatchers.Main.immediate) {
                                if (observation != null) {
                                    if (samples.size == 8) samples.removeAt(0)
                                    samples.add(observation)
                                    faceTip = framingTip(shot.shotSize, observation)
                                } else faceTip = "Waiting for camera"
                            }
                            delay(500)
                        }
                    } finally {
                        detector.close()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e !is Exception && e !is LinkageError) throw e
                if (isActive) faceTip = "Face check unavailable"
            }
        }
    }

    private fun finishTake(target: ShotSession, onFinished: () -> Unit = {}) {
        sampling?.cancel()
        sampling = null
        faceTip = null
        val observations = samples.toList()
        samples.clear()
        replay?.stop()
        replay = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        lifecycleScope.launch {
            val saved = target.finish { observations }
            if (saved && target === live) target.state.value.takes.lastOrNull()?.let(::saveReview)
            if (!saved) showHint("Couldn’t review this take. Try again.")
            if (target === demo) demo.onPose(walk.first())
            onFinished()
        }
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (installInProgress) completeArInstall()
        refreshArAvailability()
        if (session === live) checkCamera()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("arInstallPending",installInProgress)
        super.onSaveInstanceState(outState)
    }

    private fun refreshArAvailability() {
        availabilityJob?.cancel()
        availability = checkArAvailability(this)
        availabilityJob = lifecycleScope.launch {
            // ARCore may be waiting for its asynchronous compatibility check.
            for (attempt in 1..10) {
                if (availability != ArAvailability.UNKNOWN) break
                delay(250)
                availability = checkArAvailability(this@StudioActivity)
            }
            CameraDiagnostics.record("Studio AR availability: $availability")
        }
    }

    private fun installArServices() {
        if (!foreground || !availability.canInstall || installInProgress) return
        CameraDiagnostics.record("AR install/update requested: $availability")
        try {
            installInProgress = ArCoreApk.getInstance().requestInstall(this,true) ==
                ArCoreApk.InstallStatus.INSTALL_REQUESTED
            CameraDiagnostics.record("AR install pending: $installInProgress")
        } catch (failure: Exception) {
            reportInstallFailure(failure)
        } catch (failure: LinkageError) {
            reportInstallFailure(failure)
        }
        if (!installInProgress) refreshArAvailability()
    }

    private fun completeArInstall() {
        installInProgress = false
        try {
            val result = ArCoreApk.getInstance().requestInstall(this,false)
            CameraDiagnostics.record("AR install/update return: $result")
            if (result != ArCoreApk.InstallStatus.INSTALLED)
                showHint("AR services aren’t ready. You can try again.")
        } catch (failure: Exception) {
            reportInstallFailure(failure)
        } catch (failure: LinkageError) {
            reportInstallFailure(failure)
        }
    }

    private fun reportInstallFailure(failure: Throwable) {
        installInProgress = false
        CameraDiagnostics.record("AR install/update did not complete: ${failure.javaClass.simpleName}")
        showHint("AR services aren’t ready. You can try again.")
    }

    private fun checkCamera() {
        when {
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> startCamera()
            !permissionRequested -> {
                permissionRequested = true
                permission.launch(Manifest.permission.CAMERA)
            }
            else -> status = CameraStatus.DENIED
        }
    }

    private fun retryCamera() {
        if (status == CameraStatus.DENIED && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
        } else {
            permissionRequested = false
            checkCamera()
        }
    }

    private var foreground = false
    private val waitForCleanCamera = Runnable { startCamera() }

    private fun startCamera() {
        if (!foreground || session !== live || isFinishing) return
        if (com.framelock.app.capture.CaptureQueue.busy) {
            content.removeCallbacks(waitForCleanCamera)
            content.postDelayed(waitForCleanCamera, 100)
            return
        }
        if (running) return
        status = CameraStatus.STARTING
        try {
            if (!ar.resume(this)) {
                showError(IllegalStateException("AR services unavailable at session start"))
                return
            }
            running = true
            stream.start { pose ->
                runOnUiThread {
                    if (running) {
                        live.place(actors.positions)
                        live.onPose(pose)
                        content.removeCallbacks(timeout)
                        content.postDelayed(timeout, 1000)
                    }
                }
            }
            val previous = surface
            if (previous != null) {
                previous.visibility = View.VISIBLE
                previous.onResume()
            } else {
                val view = GLSurfaceView(this)
                view.setEGLContextClientVersion(2)
                view.setRenderer(PreviewRenderer(
                    ar,
                    rotation = { view.display?.rotation ?: 0 },
                    onFrame = { frame ->
                        actors.onFrame(frame)?.let { message -> runOnUiThread { if (running) showHint(message) } }
                        if (actors.positions.b == null && frame.timestamp - lastProbe > 120_000_000L) {
                            lastProbe = frame.timestamp
                            val hit = actors.hasSurface(frame, view.width * .5f, view.height * .42f)
                            runOnUiThread { if (running) floorReady = hit }
                        }
                        stream.onFrame(frame)
                    },
                    floorScene = {
                        actors.floorAnchors?.let { anchors ->
                            val state = live.state.value
                            val target = state.lockedTargets[state.shot.shotNumber]
                            val spatialRoute = state.spatialRoute(anchors.a.position)
                            com.framelock.app.ar.gl.FloorScene(anchors,target,state.shot.legalSide.takeIf { state.hasLock && !state.shot.intentionalLineCross },spatialRoute)
                        }
                    },
                    onError = { error -> runOnUiThread { if (running) showError(error) } }
                ))
                surface = view
                content.addView(view, 0)
            }
            status = CameraStatus.READY
        } catch (e: Exception) {
            showError(e)
        } catch (e: LinkageError) {
            showError(e)
        }
    }

    private fun showError(error: Throwable) {
        Log.e(TAG, "AR camera failed", error)
        CameraDiagnostics.record("Studio AR start or session failure: ${error.javaClass.simpleName}")
        if (live.state.value.recording) finishTake(live)
        stopCamera()
        runCatching { actors.reset() }
        runCatching { ar.close() }
        session = demo
        status = CameraStatus.UNAVAILABLE
        refreshArAvailability()
        showHint("AR couldn’t start. You can rehearse without AR.")
    }

    private fun stopCamera() {
        if (!running) return
        running = false
        floorReady = false
        stream.stop()
        content.removeCallbacks(timeout)
        live.loseTracking()
        surface?.onPause()
        surface?.visibility = View.INVISIBLE
        runCatching { ar.pause() }.onFailure {
            CameraDiagnostics.record("Studio AR pause failed: ${it.javaClass.simpleName}")
        }
        status = CameraStatus.STARTING
    }

    override fun onPause() {
        foreground = false
        availabilityJob?.cancel()
        content.removeCallbacks(waitForCleanCamera)
        if (session.state.value.recording) finishTake(session)
        stopCamera()
        super.onPause()
    }

    override fun onDestroy() {
        content.removeCallbacks(clearHint)
        runCatching { actors.reset() }
        runCatching { ar.close() }
        super.onDestroy()
    }

    private companion object { const val TAG = "ArActivity" }
}
