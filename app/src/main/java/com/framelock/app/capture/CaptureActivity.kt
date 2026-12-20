package com.framelock.app.capture

import androidx.core.net.toUri
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.ui.*
import com.framelock.app.ui.Composition
import androidx.compose.foundation.background
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.SystemClock
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.Locale
import com.framelock.app.memory.RecreatePanel
import com.framelock.app.memory.ReferenceInput
import com.framelock.app.*
import com.framelock.app.vision.*
import com.framelock.app.ghost.PersonGhostController
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.SensorEvent
import android.hardware.SensorEventListener

class CaptureActivity : ComponentActivity() {
    private lateinit var preview: androidx.camera.view.PreviewView
    private val quality=QualitySettings()
    private var captureDetails by mutableStateOf<CaptureDetails?>(null)
    private var detailsOpen by mutableStateOf(false)
    private var dismissedNotices by mutableStateOf(emptySet<CaptureNotice>())
    private var recordingHasAudio by mutableStateOf<Boolean?>(null)
    private var micDenied = false
    private var originalRequest = CaptureRequested(tier = Tier.Original, analysis = false)
    private val original=OriginalCamera(this, onLaunch = {
        showOriginalDetails(CaptureActual(tier = Tier.Original))
    }, onLowStorage = {
        showOriginalDetails(CaptureActual(storage = true))
    }) { file ->
        if (file != null) {
            val request = originalRequest
            CaptureQueue.worker.post {
                val actual = CaptureActual(tier = Tier.Original).withFileEvidence(readCaptureFile(file))
                val summary = CaptureDetails(request,actual)
                val launchNotices = buildCaptureNotices(request,CaptureActual(tier = Tier.Original))
                (buildCaptureNotices(request,actual) - launchNotices.toSet()).forEach {
                    CameraDiagnostics.record("${it.severity} ${it.kind} ${it.message}")
                }
                CameraDiagnostics.record("Original capture requested=$request actual=$actual")
                runCatching { ClipRecords.update(file) { it.copy(captureDetails = summary) } }
                    .onFailure { CameraDiagnostics.record("Original capture details could not be saved") }
                runOnUiThread {
                    if (!isDestroyed) openLibrary(file)
                }
            }
        } else {
            Toast.makeText(this,"No capture returned",Toast.LENGTH_SHORT).show()
            connect()
        }
    }
    private fun showOriginalDetails(actual: CaptureActual) {
        captureDetails = CaptureDetails(originalRequest,actual)
        buildCaptureNotices(originalRequest,actual).forEach {
            CameraDiagnostics.record("${it.severity} ${it.kind} ${it.message}")
        }
    }

    private fun launchOriginal(target: Mode) {
        originalRequest = captureDetails?.takeIf { it.actual.unavailable && target == mode }?.requested
            ?: CaptureRequested(tier = Tier.Original, analysis = false)
        dismissedNotices = emptySet()
        optionsVisible=false
        disconnect()
        original.launch(target)
    }
    private val frames=object:Runnable {
        override fun run() {
            if(!foreground || engine==null) return
            val texture=preview.getChildAt(0) as? TextureView
            texture?.surfaceTexture?.let { onSurfaceTextureUpdated(it,texture) }
            preview.postDelayed(this,80)
        }
    }
    private lateinit var frame: FrameLayout
    private lateinit var people:PersonGhostController
    private var ghostOn by mutableStateOf(false)
    private var poseReferenceOpen by mutableStateOf(false)
    private var analysisAvailable by mutableStateOf(false)
    private var subjectProbe by mutableStateOf<ArFaceProbe?>(null)
    private val framingCue by lazy { intent.getStringExtra("framingCue") }
    private val sceneContext by lazy { CaptureSceneContext.decode(intent.getStringExtra(CaptureSceneContext.EXTRA)) }
    private var status by mutableStateOf("Getting your camera ready")
    private lateinit var memory: RecreatePanel
    @Volatile private var recreate = false
    private var comparisonId: String? = null
    private var memoryVisible by mutableStateOf(false)
    private val coach by lazy { intent.getStringExtra("coachShot")?.let { id -> AssetShotLibrary.load(assets).find { it.id == id }?.let(::recipe) } }
    private val staticCoachShot by lazy { AssetShotLibrary.load(assets).first { it.id == "static" }.defaults }
    private var coachHint by mutableStateOf("")
    private val motion = java.util.ArrayDeque<com.framelock.core.model.MotionSample>()
    private val gyro by lazy { com.framelock.app.ar.GyroRecorder(this) { sample ->
        motion.addLast(sample)
        while (motion.isNotEmpty() && sample.timestampMs - motion.first.timestampMs > 2000) motion.removeFirst()
    } }
    private var mode by mutableStateOf(Mode.PHOTO)
    private var preferredId: String? = null
    private var optionsVisible by mutableStateOf(false)
    private var option = 0
    private var permissionAttempted = false
    private var coaching by mutableStateOf<Coaching?>(null)
    private var expandedPreview by mutableStateOf(false)
    private var coachMenu by mutableStateOf(false)
    private var facesEnabled by mutableStateOf(false)
    private var explainGuides by mutableStateOf(false)
    private var audio by mutableStateOf(false)
    private var profile by mutableStateOf<Profile?>(null)
    private var guides by mutableStateOf(true)
    private var opacity by mutableFloatStateOf(.85f)
    private var tool by mutableStateOf(Tool.OFF)
    private var overrideGuide by mutableStateOf<String?>(null)
    private var yaw by mutableFloatStateOf(0f)
    private var tilt by mutableFloatStateOf(0f)
    private var steady by mutableStateOf<Boolean?>(null)
    private var style by mutableStateOf(Composition.NONE)
    private var poseExample by mutableStateOf(false)
    private var scoutOpen by mutableStateOf(false)
    private var chosenLight by mutableStateOf<Observation?>(null)
    private val smart = SmartCapture()
    private var armed by mutableStateOf(false)
    private var roll by mutableStateOf<Float?>(null)
    private var pitch by mutableStateOf<Float?>(null)
    private var gyroTime = 0L
    private val ghostGyro=com.framelock.app.ghost.GyroHistory()
    private var moving = true
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val orientation = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
                val axis=com.framelock.app.ghost.displayGyro(v[0].toDouble(),v[1].toDouble(),v[2].toDouble(),preview.display?.rotation ?: 0)
                ghostGyro.add(event.timestamp,axis.x,axis.y,axis.z)
                val now=System.nanoTime()
                val dt=(now-gyroTime)/1e9f
                if (dt in 0f..0.25f) {
                    yaw-=v[1]*dt
                    tilt+=v[0]*dt
                }
                gyroTime = now
                moving = v[0]*v[0]+v[1]*v[1]+v[2]*v[2] > .0064f
                steady=!moving
            } else {
                roll = kotlin.math.atan2(-v[0],v[1])
                pitch = kotlin.math.atan2(v[2],kotlin.math.hypot(v[0],v[1]))
            }
        }
    }

    private fun arm(value: Boolean) {
        coaching=null
        smart.arm(value)
        armed = value
    }

    private var foreground = false
    private var engine: XEngine? = null
    private var stage by mutableStateOf(Stage.CLOSED)
    private var plan by mutableStateOf<CameraPlan?>(null)
    private var started = 0L
    private var waitingSince = 0L
    private val retryOpen = Runnable { connect() }
    private val tick = object : Runnable {
        override fun run() {
            if (stage != Stage.RECORDING) return
            val seconds = (SystemClock.elapsedRealtime() - started) / 1000
            status = String.format(Locale.US, "● REC   %02d:%02d   ·   %s", seconds / 60, seconds % 60,
                if (recordingHasAudio == true) "Mic active" else "Silent")
            if (coach?.id == "static") {
                val shot = staticCoachShot
                val result = com.framelock.core.continuity.ShakeRule.evaluate(com.framelock.core.continuity.RuleContext(com.framelock.core.model.SceneSetup(emptyList()), shot, emptyList(), motionSamples = motion.toList()))
                coachHint = guidance(listOf(result), coach!!.movement)
            }
            preview.postDelayed(this, 250)
        }
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) connect() else unavailable("Camera permission needed. Tap Retry or allow it in Settings.")
    }
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        audio = it
        micDenied = !it
        if (!it) captureDetails?.let { details ->
            val requested = details.requested.copy(audio = true)
            val actual = details.actual.copy(audio = false)
            val warning = buildCaptureNotices(requested,actual).filter { notice -> notice.kind == NoticeKind.AUDIO }
            warning.forEach { notice -> CameraDiagnostics.record("${notice.severity} ${notice.kind} ${notice.message}") }
            dismissedNotices = dismissedNotices - warning.toSet()
            captureDetails = CaptureDetails(requested,actual)
        }

    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferredId = savedInstanceState?.getString("preferredCamera")
        mode = if ((savedInstanceState?.getBoolean("video") ?: (coach != null || intent.getBooleanExtra("projectCapture", false)))) Mode.VIDEO else Mode.PHOTO
        profile = when {
            intent.getBooleanExtra("recreate",false) -> Profile.FRAME_MEMORY
            coach != null -> Profile.forShot(coach?.id,true)
            else -> null
        }
        val shape=guideFor(coach?.id.orEmpty()).shape
        if (shape in listOf(Shape.PORTRAIT,Shape.FACE,Shape.BODY)) profile=Profile.PORTRAIT
        if (shape==Shape.PAIR || shape==Shape.SHOULDER) profile=Profile.DIALOGUE
        FrameLockStyle.init(this)
        frame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        original.restore(savedInstanceState)
        preview = androidx.camera.view.PreviewView(this).apply {
            implementationMode=androidx.camera.view.PreviewView.ImplementationMode.COMPATIBLE
            scaleType=androidx.camera.view.PreviewView.ScaleType.FIT_CENTER
        }
        frame.addView(preview)
        frame.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                frame.post { fitPreview() }
            }
        }
        memory = RecreatePanel(this, ::exitRecreate, { if (stage == Stage.READY) trigger() })
        frame.addView(memory.ghost)
        installPersonGhost()
        coachHint = coach?.prepare.orEmpty()
        setContent {
            androidx.activity.compose.BackHandler(!idle || memoryVisible) {
                if (stage == Stage.CLOSED) finish() else if (memoryVisible) exitRecreate() else if (stage == Stage.RECORDING) trigger()
            }
            androidx.compose.runtime.LaunchedEffect(stage) {
                if (stage==Stage.READY && intent.getBooleanExtra("openCoach",false)) {
                    intent.removeExtra("openCoach")
                    coachMenu=true
                }
            }
            if (optionsVisible) Options()
            if (coachMenu) CoachMenu(coaching,mode==Mode.PHOTO,{coachMenu=false}) {
                arm(false)
                facesEnabled=false
                coaching=it
                coachMenu=false
            }
            if (detailsOpen) captureDetails?.let { details ->
                val snapshot = if (mode == Mode.VIDEO && details.requested.audio == null &&
                    details.actual.tier == Tier.Standard)
                    details.copy(requested = details.requested.copy(audio = audio || micDenied)) else details
                CaptureDetailsPanel(snapshot) { detailsOpen = false }
            }
            if (explainGuides) androidx.compose.ui.window.Dialog({ explainGuides = false }) {
                Pane("Face guides") {
                    Body("With everyone’s permission, follow up to two faces on this phone. Arrows help you frame the shot. Guides stay out of saved photos and videos.")
                    Action("Turn on guides", Glyph.Mark) { facesEnabled = true; explainGuides = false }
                    Action("Cancel", primary = false) { explainGuides = false }
                }
            }
            if(poseReferenceOpen) PoseReferencePicker()
            if (scoutOpen) ScoutDialog("",plan?.id,{ scoutOpen=false }) { chosenLight=it }
            val immersive=expandedPreview && (stage==Stage.READY || stage==Stage.RECORDING)
            androidx.activity.compose.BackHandler(immersive && stage==Stage.READY) { expandedPreview=false }
            StudioTheme(null, null) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if(!immersive) Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundAction(Glyph.Back, "Back") { if (idle) finish() }
                        Box(Modifier.weight(1f)) { Label(if (memoryVisible) "Frame Memory" else intent.getStringExtra("shotTitle") ?: coach?.id?.replace('_', ' ') ?: "Camera", Lime) }
                        if (analysisAvailable && !memoryVisible && !scoutOpen && (stage == Stage.READY || stage == Stage.RECORDING)) {
                            Box(Modifier.glass(24.dp).clickable {
                                arm(false); disablePersonGhost(); if (facesEnabled) facesEnabled = false else explainGuides = true
                            }.padding(horizontal = 12.dp, vertical = 14.dp)) {
                                Body(if (facesEnabled) "Guides on" else "Face guides", if (facesEnabled) Lime else Paper)
                            }
                        }
                        if (idle && !memoryVisible) {
                            if(analysisAvailable && people.available && stage==Stage.READY) RoundAction(Glyph.Mark,"Ghost",ghostOn) {
                                arm(false)
                                facesEnabled=false
                                ghostOn=people.setActive(!ghostOn)
                                if(!ghostOn && !people.supported) Toast.makeText(this@CaptureActivity,people.status,Toast.LENGTH_LONG).show()
                            }
                            if (analysisAvailable) RoundAction(Glyph.Light, "LightScout") { arm(false); disablePersonGhost(); scoutOpen=true }
                            RoundAction(Glyph.Gallery, "Gallery") { openLibrary(null) }
                            if (stage == Stage.READY && mode == Mode.PHOTO) RoundAction(Glyph.Mark, "Frame Memory") {
                                arm(false)
                                disablePersonGhost()
                                recreate = true
                                memoryVisible = true
                                memory.show()
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                        AndroidView({ frame }, Modifier.fillMaxSize())
                        if(immersive) {
                            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                                RoundAction(Glyph.Close,"Exit full screen") { expandedPreview=false }
                            }
                            Box(Modifier.align(Alignment.BottomCenter).padding(22.dp).glass(42.dp).padding(7.dp)) {
                                val alternate=if(stage==Stage.READY) engine?.alternateCameraId() else null
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                val recording=stage==Stage.RECORDING
                                val name=if(recording) "Stop video" else if(mode==Mode.VIDEO) "Record video" else "Take photo"
                                Box(Modifier.size(70.dp).background(if(recording) Coral else if(mode==Mode.VIDEO) Lime else Paper,
                                    androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel=name) { trigger() },
                                    contentAlignment=Alignment.Center) {
                                    Symbol(if(recording) Glyph.Stop else if(mode==Mode.VIDEO) Glyph.Play else Glyph.Camera,28.dp,Ink)
                                }
                                if(alternate!=null) RoundAction(Glyph.FlipCamera,flipCameraLabel()) { flipCamera(alternate) }
                                }
                            }
                        }
                        if (facesEnabled && !ghostOn && !scoutOpen && !memoryVisible && (stage == Stage.READY || stage == Stage.RECORDING)) (preview.getChildAt(0) as? TextureView)?.let { FaceGuides(it) }
                        if (!immersive && coaching==null && !memoryVisible && !ghostOn && (guides || scoutOpen)) plan?.let { p ->
                            val aspect = p.preview.width.toFloat()/p.preview.height
                            val id=overrideGuide ?: coach?.id ?: profile?.name?.lowercase().orEmpty()
                            val g=remember(id,style) { if(style==Composition.NONE) guideFor(id) else guideFor(style.name.lowercase()).copy(style=style.name) }
                            Box(Modifier.align(Alignment.Center).aspectRatio(if (p.rotation%180==0) aspect else 1f/aspect).alpha(opacity).clipToBounds()) {
                                val probe=subjectProbe
                                val body=g.shape==Shape.BODY
                                val subjectGuide=g.shape in setOf(Shape.FACE,Shape.PORTRAIT,Shape.BODY) && !scoutOpen
                                val activeAnalysis=subjectGuide && analysisAvailable && NativeVision.supported && stage in setOf(Stage.READY,Stage.RECORDING)
                                var evidence by remember(p.id,g) { mutableStateOf<FaceCheck?>(null) }
                                DisposableEffect(probe,activeAnalysis,g,p.id) {
                                    probe?.invalidateEvidence()
                                    probe?.bodyEnabled=activeAnalysis && g.shape in setOf(Shape.PORTRAIT,Shape.BODY)
                                    probe?.enabled=activeAnalysis
                                    onDispose { probe?.enabled=false; probe?.invalidateEvidence() }
                                }
                                LaunchedEffect(probe,activeAnalysis,g,p.id) {
                                    evidence=null
                                    while(activeAnalysis) {
                                        evidence=probe?.latest?.takeIf { it.epoch.isEmpty() && it.cameraId==p.id &&
                                            System.nanoTime()-it.processedNs in 0..1_500_000_000L }
                                        kotlinx.coroutines.delay(200)
                                    }
                                }
                                val target=if(body) targetBodyRegion(g) else targetFaceRegion(g)
                                val measured=if(body) evidence?.body?.fullBounds else evidence?.geometry?.bounds
                                if(!scoutOpen) GuideOverlay(Composition.valueOf(g.style),poseExample,null,Modifier.fillMaxSize())
                                LiveDrawing(g,p.id,analysisAvailable,tool,roll,if(steady==null || g.shape!=Shape.ROTATE) null else if(g.motion=="tilt") tilt else yaw,
                                    if(g.shape==Shape.HOLD || g.shape==Shape.PRODUCT) steady else null,scoutOpen,
                                    subjectGuide,subjectAlignment(measured,target))
                                if(subjectGuide) AndroidView({ SubjectGeometryView(it) },Modifier.fillMaxSize(),
                                    update={ it.update(evidence?.geometry,target,evidence?.body,body) })
                                if(subjectGuide && !NativeVision.supported) Box(Modifier.align(Alignment.TopCenter).glass().padding(6.dp)) {
                                    Label("Subject landmarks unavailable",Muted)
                                }
                            }
                        }
                        if (coaching==null && !memoryVisible && !scoutOpen) Column(Modifier.align(Alignment.TopEnd).padding(top=66.dp,end=10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if(framingCue!=null && stage!=Stage.RECORDING) Label("AR paused · 2D only",Muted)
                        }
                        if (!immersive && coaching==null && !memoryVisible && !scoutOpen && analysisAvailable && (stage == Stage.READY || stage == Stage.RECORDING)) {
                            val evidence by VisualAnalysisRuntime.hint.collectAsState()
                            val observation by VisualAnalysisRuntime.observation.collectAsState()
                            LaunchedEffect(armed) {
                                while (armed) {
                                    if (DeviceCapabilityEngine.thermal(applicationContext)>=2) arm(false)
                                    kotlinx.coroutines.delay(500)
                                }
                            }
                            LaunchedEffect(observation,armed) {
                                val sample = observation ?: return@LaunchedEffect
                                val now = System.nanoTime()
                                val eligible = sample.camera == plan?.id && sample.epoch.isEmpty() &&
                                    now-sample.time in 0..400_000_000L && now-gyroTime in 0..300_000_000L &&
                                    !moving && sample.focus in listOf(2,4) && sample.image.detail>.012 &&
                                    sample.image.highlights<.10 && sample.image.shadows<.25 &&
                                    stage==Stage.READY && mode==Mode.PHOTO && foreground && !optionsVisible && !scoutOpen
                                if (smart.update(sample.time/1_000_000,eligible)) trigger()
                            }
                            var advice by remember { mutableStateOf<String?>(null) }
                            LaunchedEffect(evidence, plan?.id) {
                                val sample = evidence
                                advice = sample?.takeIf { it.cameraId == plan?.id && System.nanoTime() - it.atNs in 0L..800_000_000L }?.text
                                kotlinx.coroutines.delay(800)
                                advice = null
                            }
                            val appearance = observation?.takeIf { it.camera==plan?.id && System.nanoTime()-it.time in 0..850_000_000L }?.image
                            val alignment = chosenLight?.let { chosen -> appearance?.let {
                                if (kotlin.math.abs(it.center-chosen.image.center)<.06) "Center brightness matches your sample" else "Compare center brightness with your sample"
                            } }
                            val leveling = if (profile==Profile.ARCHITECTURE && (kotlin.math.abs(roll ?: 0f)>.05f || kotlin.math.abs(pitch ?: 0f)>.09f)) "Level the phone for straight verticals" else null
                            primaryCue(advice,leveling,alignment,appearance?.advice(LightIntent.BALANCED),
                                style.tip.takeIf { guides && it.isNotBlank() },if (poseExample) "Optional pose · align shoulders with the outline" else null)?.let { message ->
                                if (framingCue == null) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).glass().padding(8.dp)) { Body(message, Paper) }
                            }
                        }
                        if(!ghostOn && !immersive && !memoryVisible && !scoutOpen && stage==Stage.READY) {
                            val cam=engine?.camera
                            val zoom=cam?.cameraInfo?.zoomState?.value
                            val zoomSteps=zoom?.let { zoomChips(it.minZoomRatio,it.maxZoomRatio) }.orEmpty()
                            val active=coaching
                            val actualZoom=zoom?.zoomRatio ?: 1f
                            if(active!=null && !coachMenu) plan?.let { camera ->
                                val aspect=camera.preview.width.toFloat()/camera.preview.height
                                LiveCoach(preview.getChildAt(0) as? TextureView ?: return@let,active,zoomSteps,if(camera.rotation%180==0) aspect else 1f/aspect,
                                    { if(System.nanoTime()-gyroTime in 0..300_000_000L) !moving else null }) {
                                    if(foreground && hasWindowFocus() && !coachMenu && coaching==active &&
                                        stage==Stage.READY && mode==Mode.PHOTO && !moving) trigger()
                                }
                            }
                            if(zoomSteps.size>1 && !armed && active!=null) Row(Modifier.align(Alignment.TopCenter).padding(top=74.dp)
                                .background(Ink.copy(.9f),androidx.compose.foundation.shape.RoundedCornerShape(24.dp))) {
                                zoomSteps.forEach { factor ->
                                    Box(Modifier.size(48.dp).clickable {
                                        coaching=coaching?.copy(auto=false)
                                        cam?.cameraControl?.setZoomRatio(factor)
                                    },contentAlignment=Alignment.Center) {
                                        Body(if(factor<1) "0.5×" else factor.toInt().toString()+"×",if(kotlin.math.abs(actualZoom-factor)<.05f) Lime else Paper)
                                    }
                                }
                            }
                            if(active==null && !armed && (mode==Mode.PHOTO || plan?.output?.fps!=0)) {
                                Box(Modifier.align(Alignment.CenterEnd).padding(8.dp)) {
                                    RoundAction(Glyph.Expand,"Full screen") { expandedPreview=true }
                                }
                            }
                            Box(Modifier.align(Alignment.TopEnd).padding(8.dp).glass(24.dp,true).clickable {
                                    if(armed) arm(false)
                                    coaching=coaching?.copy(auto=false)
                                    coachMenu=true
                                }.padding(16.dp)) { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                                    Symbol(Glyph.Mark,18.dp,Lime)
                                    Body(if(active==null) "AI Coach" else "Edit coach",Paper)
                                } }
                        }
                        if (!immersive && coaching==null && !scoutOpen) Column(Modifier.align(Alignment.BottomCenter).padding(10.dp).glass(18.dp).padding(12.dp)) {
                            if(ghostOn) {
                                Body(people.status,Paper)
                                if(com.framelock.app.BuildConfig.DEBUG && stage==Stage.READY && !people.scanActive) {
                                    Action("Check face mesh",primary=false) { people.verifyFaceMesh() }
                                }
                                if(people.bodyGuideAvailable && people.bodyLocked) {
                                    Body("Pose target · ${people.bodyTargetName ?: "Not verified"}",Paper)
                                    people.bodyPoseStatus?.let { Body(it,Paper) }
                                    people.bodyReferenceNotice?.let { Body(it,Muted) }
                                    if(stage==Stage.READY && !people.scanActive) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        Box(Modifier.weight(1f)) { Action("Relaxed arms",primary=false) { people.useRelaxedPose() } }
                                        Box(Modifier.weight(1f)) { Action("Pose reference",primary=false) { poseReferenceOpen=true } }
                                    }
                                }
                                if(people.scanActive) {
                                    Body(people.scanProgress,Paper)
                                    Action("Skip scan",primary=false) { people.skipScan() }
                                }
                                if(stage==Stage.READY) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.weight(1f)) { Action("Clear",primary=false) { people.clear() } }
                                    people.slotRoles.forEach { role ->
                                        Box(Modifier.weight(1f)) { Action("Replace $role",primary=false) { people.replace(role) } }
                                    }
                                }
                                if(stage==Stage.READY) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    people.slotRoles.forEach { role ->
                                        Box(Modifier.weight(1f)) { Action("Refresh $role",primary=false) { people.refresh(role) } }
                                    }
                                }
                                if(stage==Stage.READY && !people.scanActive) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    people.slotRoles.forEach { role ->
                                        Box(Modifier.weight(1f)) { Action("Rescan $role",primary=false) { people.rescan(role) } }
                                    }
                                }
                            }
                            if (armed) Action("Cancel auto photo · hold steady",primary=false) { arm(false) }
                            Body(status, if (stage == Stage.RECORDING) Coral else Paper)
                            if (coachHint.isNotBlank() && !memoryVisible && (!guides || coach?.id in listOf("dolly_out","pull_out"))) Body(coachHint, Paper)
                        }
                    }
                    if (!memoryVisible && !scoutOpen) captureDetails?.let { details ->
                        val notices = buildCaptureNotices(details.requested,details.actual).filterNot { it in dismissedNotices }
                        CaptureNoticeBanner(notices,{ detailsOpen = true },{ dismissedNotices = dismissedNotices + notices })
                    }
                    if(stage==Stage.CLOSED) {
                        OriginalOptions()
                        if (captureDetails != null) Action("Capture details", primary = false) { detailsOpen = true }
                    }
                    if(!immersive && coaching==null && stage==Stage.READY && !memoryVisible && !scoutOpen) engine?.camera?.let { cam ->
                        cam.cameraInfo.zoomState.value?.let { zoom ->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center) {
                                zoomChips(zoom.minZoomRatio,zoom.maxZoomRatio).forEach { ratio ->
                                    Box(Modifier.clickable { cam.cameraControl.setZoomRatio(ratio) }.padding(14.dp)) { Body("$ratio×",Paper) }
                                }
                            }
                        }
                    }
                    if (memoryVisible) AndroidView({ memory.panel }, Modifier.fillMaxWidth().heightIn(max=310.dp).fillMaxHeight(if(androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height < with(androidx.compose.ui.platform.LocalDensity.current) { 480.dp.roundToPx() }) .52f else 1f))
                    else if (!scoutOpen && !immersive) {
                        val alternate = if (stage == Stage.READY) engine?.alternateCameraId() else null
                        CameraControls(
                            mode, stage, audio, granted(Manifest.permission.CAMERA), plan?.output?.fps != 0,
                            ::select, ::trigger, { arm(false); optionsVisible = true }, mic = {
                                micDenied = false
                                if (audio) audio = false
                                else if (granted(Manifest.permission.RECORD_AUDIO)) audio = true
                                else microphone.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            flipLabel = alternate?.let { flipCameraLabel() },
                            flip = { alternate?.let(::flipCamera) }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Options() {
        val device by produceState<DeviceCapabilityProfile?>(null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DeviceCapabilityEngine.discover(applicationContext)
            }
        }
        var expanded by remember { mutableStateOf("") }
        val manager = getSystemService(android.hardware.camera2.CameraManager::class.java)
        val cameras = remember { runCatching {
            manager.cameraIdList.map { id ->
                val info = manager.getCameraCharacteristics(id)
                val facing = when (info[android.hardware.camera2.CameraCharacteristics.LENS_FACING]) {
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK -> "Rear"
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    else -> "External"
                }
                id to "$facing · Camera $id"
            }
        }.getOrDefault(emptyList()) }
        fun choose(id: String?, index: Int) {
            optionsVisible = false
            preferredId = id
            option = index
            restart()
        }
        androidx.compose.ui.window.Dialog({ optionsVisible = false }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Pane("Camera settings") {
                    fun toggle(name: String) { expanded = if (expanded == name) "" else name }
                    ToggleRow("Visual guides",guides) { guides=it }
                    if (guides) {
                        val alphaState=androidx.compose.material3.rememberSliderState(opacity,0,.15f..1f)
                        androidx.compose.material3.Slider(alphaState,{ alphaState.value=it; opacity=it },colors=androidx.compose.material3.SliderDefaults.colors(thumbColor=Lime,activeTrackColor=Lime))
                        Body("Guide opacity · tap a textured detail to follow it. Hold to reset.")
                        Action("Visual tools · "+tool.name,Glyph.Grid,false) { toggle("tools") }
                        if (expanded=="tools") {
                            Body("Zebra at 240/255 · Detail shows strong edges, not focus confirmation.")
                            Tool.entries.forEach { item -> Action(item.name,primary=tool==item) { tool=item; optionsVisible=false } }
                        }
                    }
                    if (captureDetails != null) Action("Capture details", primary = false) {
                        optionsVisible = false
                        detailsOpen = true
                    }
                    QualityOptions()
                    Action("Smart settings · " + (profile?.name ?: "Auto"), Glyph.Settings,false) { toggle("profile") }
                    profile?.let { intent ->
                        Body(intent.objective,Paper)
                        Body(engine?.feedback ?: "Waiting for camera")
                        device?.let { info ->
                            val lens = recommend(intent,info.cameras)
                            Body(if (lens==null) "Lens recommendation unavailable" else "Lens suggestion · Camera ${lens.id} · ${intent.lens.name.lowercase()}")
                        }
                        if (intent.cinema && mode==Mode.VIDEO) plan?.output?.fps?.takeIf { it>0 }?.let {
                            Body("Target $it fps · creative shutter 1/${it*2} s · exposure stays automatic")
                        }
                    }
                    if (expanded=="profile") {
                        Action("Use device defaults",primary=false) { profile=null; overrideGuide=null; choose(preferredId,0) }
                        Profile.entries.forEach { intent ->
                            Action(intent.name.replace('_',' '),primary=profile==intent) {
                                overrideGuide=intent.name.lowercase()
                                style=Composition.NONE
                                guides=true
                                profile=intent
                                choose(preferredId,0)
                            }
                        }
                    }
                    Action("Composition · ${style.name}",Glyph.Grid,false) { toggle("composition") }
                    if (expanded=="composition") Composition.entries.forEach { choice ->
                        Action(choice.name.replace('_',' '),primary=choice==style) { style=choice; guides=true; optionsVisible=false }
                    }
                    ToggleRow("Pose Director · manual outline",poseExample) { poseExample=it }
                    if (mode==Mode.PHOTO) {
                        Body("Smart Capture takes one photo after 0.9 s of steady motion, focus lock and usable exposure.")
                        val canArm = smartAvailable(device?.gyro==true, analysisAvailable, device?.cameras?.find { it.id==plan?.id },DeviceCapabilityEngine.thermal(applicationContext))
                        if (!canArm) Body("Needs autofocus, gyro, active analysis and a cool phone. Use the manual shutter.")
                        Action("Arm one photo",Glyph.Camera,false,enabled=canArm && stage==Stage.READY) {
                            optionsVisible=false
                            arm(true)
                        }
                    }
                    Action("Device compatibility", Glyph.Info,false) { toggle("device") }
                    if (expanded=="device") {
                        Body(if (analysisAvailable) "Visual guidance · 3D available through AR practice when tracked" else "Standard capture · use manual guides")
                        Body(when(device?.spatial) { true -> "ARCore supported"; false -> "ARCore unavailable"; null -> "AR support unknown" })
                        if (experience()==Experience.PRO) Body(device?.report ?: "Checking camera controls…")
                    }
                    cameras.forEach { (id, label) ->
                        Action(label, Glyph.Camera, plan?.id == id) { choose(id, 0) }
                    }
                    plan?.let { config ->
                        val f = config.output
                        Body("${f.width} × ${f.height}" + if (mode == Mode.VIDEO) " · ${f.fps} fps target" else " · JPEG")
                        if (config.hasSmaller) Action("Lower resolution", primary = false) { choose(config.id, option + 1) }
                    }
                    Action("Automatic quality", Glyph.Retry, false) { quality.choice=null; choose(preferredId, 0) }
                    Action("Done") { optionsVisible = false }
                }
            }
        }
    }

    private val idle get() = stage == Stage.CLOSED || stage == Stage.READY
    override fun onSaveInstanceState(outState: Bundle) {
        original.save(outState)
        outState.putBoolean("video", mode == Mode.VIDEO)
        outState.putString("preferredCamera", preferredId)
        super.onSaveInstanceState(outState)
    }

    private fun granted(name: String) = checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    @Composable private fun QualityOptions() {
        fun refresh(){ optionsVisible=false; restart() }
        if(mode==Mode.PHOTO) {
            if(quality.extensions.isNotEmpty()) {
                Action("Enhanced · "+if(quality.enhanced) "On" else "Off",primary=quality.enhanced) {
                    quality.enhanced=!quality.enhanced
                    facesEnabled=false
                    refresh()
                }
                for(ext in quality.extensions) Action(when(ext){
                    androidx.camera.extensions.ExtensionMode.NIGHT -> "Night · hold still"
                    androidx.camera.extensions.ExtensionMode.HDR -> "HDR"
                    else -> "Auto"
                },primary=false) { quality.extension=ext; quality.enhanced=true; refresh() }
            }
            if(quality.maxAvailable) Action("Max resolution",primary=quality.maximum) {
                quality.maximum=!quality.maximum
                quality.enhanced=false
                refresh()
            }
        } else {
            quality.qualities.forEach { q -> Action(videoQualityLabel(q),primary=q==quality.choice) {
                quality.choice=q; refresh()
            } }
            if(quality.fastAvailable) Action("60 fps",primary=quality.fast) { quality.fast=!quality.fast; refresh() }
            if(quality.hdrAvailable) {
                Body("HDR may look flat on SDR displays")
                Action("HDR video",primary=quality.hdr) { quality.hdr=!quality.hdr; refresh() }
            }
        }
        engine?.camera?.let { cam ->
            val exposure=cam.cameraInfo.exposureState
            if(exposure.isExposureCompensationSupported) {
                var value by remember(cam) { mutableFloatStateOf(exposure.exposureCompensationIndex.toFloat()) }
                Body("Exposure")
                androidx.compose.material3.Slider(value,{ value=it; cam.cameraControl.setExposureCompensationIndex(it.toInt()) },
                    valueRange=exposure.exposureCompensationRange.lower.toFloat()..exposure.exposureCompensationRange.upper.toFloat())
            }
        }
        OriginalOptions()
    }

    @Composable private fun OriginalOptions() {
        if(granted(Manifest.permission.CAMERA)) {
            Body("Original camera quality")
            for(target in Mode.entries) if(original.available(target))
                Action("Original camera: "+if(target==Mode.PHOTO) "Photo" else "Video",primary=false) { launchOriginal(target) }
        }
    }

    private fun select(value: Mode) {
        if (value == mode) return
        mode = value
        option = 0
        restart()
    }

    private fun flipCameraLabel() = if(plan?.mirrored==true) "Switch to rear camera" else "Switch to front camera"

    private fun flipCamera(cameraId:String) {
        if(stage!=Stage.READY) return
        preferredId=cameraId
        option=0
        restart()
    }

    private fun restart() {
        disconnect()
        plan = null
        connect()
    }

    private fun disconnect() {
        expandedPreview=false
        arm(false)
        disablePersonGhost()
        chosenLight = null
        scoutOpen = false
        waitingSince = 0L
        gyro.setActive(false)
        motion.clear()
        preview.removeCallbacks(retryOpen)
        preview.removeCallbacks(frames)
        preview.removeCallbacks(tick)
        engine?.close()
        engine = null
        stage = Stage.CLOSED
        VisualAnalysisRuntime.scopes.value=null
        roll=null
        pitch=null
        steady=null
        yaw=0f
        tilt=0f
        VisualAnalysisRuntime.hint.value = null
        VisualAnalysisRuntime.observation.value = null
        subjectProbe?.invalidateEvidence()
    }

    private fun connect() {
        if (!foreground || engine != null || original.waiting) return
        if (!granted(Manifest.permission.CAMERA)) return unavailable("Camera permission required")
        if (!granted(Manifest.permission.RECORD_AUDIO)) audio = false

        stage = Stage.OPENING
        status = "Getting your camera ready…"

        if (CaptureQueue.busy) {
            val now = SystemClock.elapsedRealtime()
            if (waitingSince == 0L) waitingSince = now
            if (now - waitingSince > 5000) {
                waitingSince = 0L
                return unavailable("Camera is still closing. Retry shortly.")
            }
            preview.removeCallbacks(retryOpen)
            preview.postDelayed(retryOpen, 100)
            return
        }
        waitingSince = 0L
        lateinit var current: XEngine
        current = XEngine(this,preview,mode,preferredId,quality,original.available(mode), onDetails = { details ->
            if (engine === current && !isDestroyed) {
                val active = if (micDenied && mode == Mode.VIDEO && details.requested.audio == null)
                    CaptureDetails(details.requested.copy(audio = true),details.actual.copy(audio = false))
                else details
                val notices = buildCaptureNotices(active.requested,active.actual)
                dismissedNotices = dismissedNotices.intersect(notices.toSet())
                captureDetails = active
                recordingHasAudio = active.actual.audio
            }
        }) { next, config, error, file ->
            CaptureQueue.worker.post {
            val metadataError = file?.let { saved ->
                runCatching {
                    sceneContext?.let { CaptureSceneContext.save(saved, it) }
                    inspectCapture(saved)
                    check(ClipRecords.sidecar(saved).exists())
                }.exceptionOrNull()
            }
            runOnUiThread {
                if (metadataError != null) Toast.makeText(applicationContext,
                    "Capture saved. Some details are unavailable.", Toast.LENGTH_SHORT).show()
                if (engine === current && foreground) {
                    stage = next
                    analysisAvailable = current.analysisAvailable
                    plan = config
                    fitPreview()
                    if (next == Stage.CLOSED) {
                        engine = null
                        if (file != null) openLibrary(file) else unavailable(error ?: "Capture unavailable")
                    } else if (next == Stage.READY && config != null) {
                        preview.removeCallbacks(frames)
                        preview.post(frames)
                        coachHint = coach?.let { "Ready when you are. " + it.movement }.orEmpty()
                        val f = config.output
                        if (intent.getBooleanExtra("recreate", false)) { intent.removeExtra("recreate"); recreate = true; memoryVisible = true; memory.show() }
                        status = error ?: if (experience() != Experience.PRO) "Camera ready" else "${f.width} × ${f.height}" +
                            if (mode == Mode.VIDEO) "   ·   ${f.fps} fps target" else "   ·   JPEG"
                    } else if (next == Stage.RECORDING) {
                        yaw=0f
                        tilt=0f
                        started = SystemClock.elapsedRealtime()
                        motion.clear()
                        if (coach?.id == "static") { gyro.setActive(true); gyro.align(started, SystemClock.elapsedRealtimeNanos()) }
                        coachHint = coach?.movement.orEmpty()

                        tick.run()
                    }

                } else if (file != null && !isDestroyed) {
                    Toast.makeText(applicationContext, "Interrupted capture saved in Review", Toast.LENGTH_SHORT).show()
                }
            }
        }
        }
        engine = current
        runCatching { current.open() }.onFailure { disconnect(); unavailable("Try Original camera quality") }
    }

    private fun fitPreview() {
        val p = plan ?: return
        if (frame.width == 0 || frame.height == 0) return
        val ratio = if (p.rotation % 180 == 0) p.preview.width.toDouble() / p.preview.height
            else p.preview.height.toDouble() / p.preview.width
        val width = minOf(frame.width, (frame.height * ratio).toInt())
        val height = (width / ratio).toInt()
        if (preview.layoutParams.width != width || preview.layoutParams.height != height)
            preview.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.CENTER)
        if (::memory.isInitialized) memory.ghost.layoutParams = FrameLayout.LayoutParams(width,height,Gravity.CENTER)
        if (::people.isInitialized) people.view.layoutParams = FrameLayout.LayoutParams(width,height,Gravity.CENTER)
    }

    private fun unavailable(reason: String) {
        stage = Stage.CLOSED
        status = reason
    }

    private fun trigger() {
        arm(false)
        comparisonId = if (recreate && mode == Mode.PHOTO) memory.referenceId else null
        if (recreate) exitRecreate()
        when (stage) {
            Stage.CLOSED -> when {
                granted(Manifest.permission.CAMERA) -> connect()
                permissionAttempted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) ->
                    startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:$packageName".toUri()))
                else -> {
                    permissionAttempted = true
                    permission.launch(Manifest.permission.CAMERA)
                }
            }
            Stage.READY -> {
                if(ghostOn) people.pauseForCapture()
                stage = if (mode == Mode.PHOTO) Stage.SAVING else Stage.STARTING
                status = if (mode == Mode.PHOTO) "Saving photo…" else "Starting video…"
                dismissedNotices = emptySet()
                engine?.shutter(audio, audio || micDenied)
            }
            Stage.RECORDING -> {
                stage = Stage.SAVING
                status = "Finalizing video…"
                engine?.stop()
            }
            else -> return
        }

    }

    private fun openLibrary(file: File?) {
        disconnect()
        if (file != null && file.extension == "mp4" && intent.getBooleanExtra("projectCapture", false)) {
            setResult(RESULT_OK, android.content.Intent().putExtra("take", file.name))
            finish()
        } else startActivity(MediaReviewActivity.intent(this, file).putExtra("reference", comparisonId.takeIf { file != null }))
        comparisonId = null
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if(people.isClosed) installPersonGhost()
        listOf(Sensor.TYPE_GRAVITY,Sensor.TYPE_GYROSCOPE).forEach { type ->
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(orientation,it,SensorManager.SENSOR_DELAY_UI) }
        }
        VisualAnalysisRuntime.pipeline.start()
        subjectProbe=ArFaceProbe(applicationContext).also { VisualAnalysisRuntime.faceProbe=it::offer }
        connect()
    }

    override fun onPause() {
        disablePersonGhost()
        people.close()
        VisualAnalysisRuntime.pipeline.stop()
        VisualAnalysisRuntime.faceProbe=null
        subjectProbe?.let { probe -> probe.enabled=false; Thread({ probe.close() },"FrameLock capture landmark close").start() }
        subjectProbe=null
        exitRecreate()
        foreground = false
        sensors.unregisterListener(orientation)
        disconnect()
        super.onPause()
    }

    private fun onSurfaceTextureUpdated(texture: SurfaceTexture,preview: TextureView) {
        if(ghostOn && stage==Stage.READY && preview.width>0 && preview.height>0) {
            val camera=plan
            val calibration=camera?.intrinsics?.takeUnless { camera.mirrored }?.let {
                com.framelock.app.ghost.displayIntrinsics(it,camera.preview.width.toDouble()/camera.preview.height,
                    camera.rotation,preview.width,preview.height)
            }
            people.updateRotation(ghostGyro.at(texture.timestamp),calibration,ghostGyro.version)
            people.offer { maxDimension ->
            val factor=maxDimension.toDouble()/maxOf(preview.width,preview.height)
            preview.getBitmap((preview.width*factor).toInt().coerceAtLeast(1),(preview.height*factor).toInt().coerceAtLeast(1))
            }
        }
        if (!recreate || stage != Stage.READY || preview.width == 0 || preview.height == 0) return
        memory.offer {
            val factor = 320.0 / maxOf(preview.width, preview.height)
            val bitmap = preview.getBitmap((preview.width * factor).toInt().coerceAtLeast(1),
                (preview.height * factor).toInt().coerceAtLeast(1)) ?: return@offer null
            val id = plan?.id
            val timestamp = texture.timestamp
            val input: () -> ReferenceInput = { ReferenceInput(bitmap,timestamp,cameraId=id) }
            input
        }
    }
    override fun onDestroy() {
        if(::people.isInitialized) people.close()
        memory.close()
        super.onDestroy()
    }
    private fun exitRecreate() {
        recreate = false
        memory.hide()
        memoryVisible = false

    }

    private fun installPersonGhost() {
        if(::people.isInitialized) frame.removeView(people.view)
        people=PersonGhostController(this,coach?.id.orEmpty(),sceneContext?.shot?.legalSide)
        // Only the preview TextureView and recorder/ImageReader surfaces feed Camera2.
        // This separate overlay View is never attached to CaptureEngine output surfaces.
        frame.addView(people.view,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        fitPreview()
    }

    @Composable
    private fun PoseReferencePicker() {
        val store=remember { com.framelock.app.memory.FrameStore(File(filesDir,"frame-memory")) }
        val frames by produceState<List<com.framelock.core.model.FrameMemory>?>(null) {
            value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.list() }
        }
        androidx.compose.ui.window.Dialog({ poseReferenceOpen=false }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Pane("Choose a pose reference") {
                    Body("Use a saved Frame Memory photo of one person with their whole body and limbs visible.")
                    val list=frames
                    if(list==null) Body("Loading saved frames…")
                    else if(list.isEmpty()) Body("No saved frames. The relaxed arms guide is available now.")
                    else list.forEach { item -> key(item.id) {
                        Action(item.name,primary=false) {
                            poseReferenceOpen=false
                            people.chooseBodyReference(store.image(item.id),item.name)
                        }
                    } }
                    Action("Cancel",primary=false) { poseReferenceOpen=false }
                }
            }
        }
    }
    private fun disablePersonGhost() {
        if(::people.isInitialized && !people.isClosed) people.setActive(false)
        ghostOn=false
    }
}
