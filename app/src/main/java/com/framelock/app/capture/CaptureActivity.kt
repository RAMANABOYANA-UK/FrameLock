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
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.SensorEvent
import android.hardware.SensorEventListener

class CaptureActivity : ComponentActivity(), TextureView.SurfaceTextureListener {
    private lateinit var preview: TextureView
    private lateinit var frame: FrameLayout
    private var recordingNotice by mutableStateOf<String?>(null)
    private var analysisAvailable by mutableStateOf(false)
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
    private var moving = true
    private val sensors by lazy { getSystemService(SensorManager::class.java) }
    private val orientation = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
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
    private var engine: CaptureEngine? = null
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
                if (recordingNotice?.contains("Audio unavailable") == true) "Silent" else if (audio) "Mic active" else "Silent")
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
        if (!it) Toast.makeText(this, "Microphone denied. Video will be silent.", Toast.LENGTH_LONG).show()

    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        preview = TextureView(this).apply { surfaceTextureListener = this@CaptureActivity }
        frame.addView(preview)
        frame.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                frame.post { fitPreview() }
            }
        }
        memory = RecreatePanel(this, ::exitRecreate, { if (stage == Stage.READY) trigger() })
        frame.addView(memory.ghost)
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
            if (explainGuides) androidx.compose.ui.window.Dialog({ explainGuides = false }) {
                Pane("Face guides") {
                    Body("With everyone’s permission, follow up to two faces on this phone. Arrows help you frame the shot. Guides stay out of saved photos and videos.")
                    Action("Turn on guides", Glyph.Mark) { facesEnabled = true; explainGuides = false }
                    Action("Cancel", primary = false) { explainGuides = false }
                }
            }
            if (scoutOpen) ScoutDialog("",plan?.id,{ scoutOpen=false }) { chosenLight=it }
            val immersive=expandedPreview && (stage==Stage.READY || stage==Stage.RECORDING)
            androidx.activity.compose.BackHandler(immersive && stage==Stage.READY) { expandedPreview=false }
            StudioTheme(null, null) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if(!immersive) Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoundAction(Glyph.Back, "Back") { if (idle) finish() }
                        Box(Modifier.weight(1f)) { Label(if (memoryVisible) "Frame Memory" else intent.getStringExtra("shotTitle") ?: coach?.id?.replace('_', ' ') ?: "Camera", Lime) }
                        if (!memoryVisible && !scoutOpen && (stage == Stage.READY || stage == Stage.RECORDING)) {
                            Box(Modifier.glass(24.dp).clickable {
                                arm(false); if (facesEnabled) facesEnabled = false else explainGuides = true
                            }.padding(horizontal = 12.dp, vertical = 14.dp)) {
                                Body(if (facesEnabled) "Guides on" else "Face guides", if (facesEnabled) Lime else Paper)
                            }
                        }
                        if (idle && !memoryVisible) {
                            if (analysisAvailable) RoundAction(Glyph.Light, "LightScout") { arm(false); scoutOpen=true }
                            RoundAction(Glyph.Gallery, "Gallery") { openLibrary(null) }
                            if (stage == Stage.READY && mode == Mode.PHOTO) RoundAction(Glyph.Mark, "Frame Memory") {
                                arm(false)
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
                                val recording=stage==Stage.RECORDING
                                val name=if(recording) "Stop video" else if(mode==Mode.VIDEO) "Record video" else "Take photo"
                                Box(Modifier.size(70.dp).background(if(recording) Coral else if(mode==Mode.VIDEO) Lime else Paper,
                                    androidx.compose.foundation.shape.CircleShape).clickable(onClickLabel=name) { trigger() },
                                    contentAlignment=Alignment.Center) {
                                    Symbol(if(recording) Glyph.Stop else if(mode==Mode.VIDEO) Glyph.Play else Glyph.Camera,28.dp,Ink)
                                }
                            }
                        }
                        if (facesEnabled && !scoutOpen && !memoryVisible && (stage == Stage.READY || stage == Stage.RECORDING)) FaceGuides(preview)
                        if (!immersive && coaching==null && !memoryVisible && (guides || scoutOpen)) plan?.let { p ->
                            val aspect = p.preview.width.toFloat()/p.preview.height
                            val id=overrideGuide ?: coach?.id ?: profile?.name?.lowercase().orEmpty()
                            val g=remember(id,style) { if(style==Composition.NONE) guideFor(id) else guideFor(style.name.lowercase()).copy(style=style.name) }
                            Box(Modifier.align(Alignment.Center).aspectRatio(if (p.rotation%180==0) aspect else 1f/aspect).alpha(opacity).clipToBounds()) {
                                if(!scoutOpen) GuideOverlay(Composition.valueOf(g.style),poseExample,null,Modifier.fillMaxSize())
                                LiveDrawing(g,p.id,analysisAvailable,tool,roll,if(steady==null || g.shape!=Shape.ROTATE) null else if(g.motion=="tilt") tilt else yaw,
                                    if(g.shape==Shape.HOLD || g.shape==Shape.PRODUCT) steady else null,scoutOpen)
                            }
                        }
                        if (coaching==null && !memoryVisible && !scoutOpen) Column(Modifier.align(Alignment.TopEnd).padding(top=66.dp,end=10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if(framingCue!=null && stage!=Stage.RECORDING) Label("AR paused · 2D only",Muted)
                            if (stage == Stage.RECORDING) recordingNotice?.let { Pane("Recording notice") { Body(it, Coral) } }
                            else if (stage == Stage.READY && !analysisAvailable) Label("Frame analysis unavailable", Muted)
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
                                if (framingCue == null && recordingNotice == null) Box(Modifier.align(Alignment.BottomCenter).padding(bottom=84.dp).glass().padding(8.dp)) { Body(message, Paper) }
                            }
                        }
                        if(!immersive && !memoryVisible && !scoutOpen && stage==Stage.READY) {
                            val zoomSteps=remember(plan) {
                                if(android.os.Build.VERSION.SDK_INT>=30) runCatching {
                                    val info=getSystemService(android.hardware.camera2.CameraManager::class.java)
                                        .getCameraCharacteristics(checkNotNull(plan).id)
                                    val range=info[android.hardware.camera2.CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE]
                                    listOf(.5f,1f,2f,3f).filter { range?.contains(it)==true }
                                }.getOrDefault(emptyList()) else emptyList()
                            }
                            val active=coaching
                            val actualZoom=engine?.reportedZoom ?: 1f
                            if(active!=null && !coachMenu) plan?.let { camera ->
                                val aspect=camera.preview.width.toFloat()/camera.preview.height
                                LiveCoach(preview,active,zoomSteps,if(camera.rotation%180==0) aspect else 1f/aspect,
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
                                        engine?.zoom(factor)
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
                        if (!immersive && coaching==null && !scoutOpen && (status!="Camera ready" || armed || coachHint.isNotBlank())) Column(Modifier.align(Alignment.BottomCenter).padding(10.dp).glass(18.dp).padding(12.dp)) {
                            if (armed) Action("Cancel auto photo · hold steady",primary=false) { arm(false) }
                            Body(status, if (stage == Stage.RECORDING) Coral else Paper)
                            if (coachHint.isNotBlank() && !memoryVisible && (!guides || coach?.id in listOf("dolly_out","pull_out"))) Body(coachHint, Paper)
                        }
                    }
                    if (memoryVisible) AndroidView({ memory.panel }, Modifier.fillMaxWidth().heightIn(max=310.dp).fillMaxHeight(if(androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height < with(androidx.compose.ui.platform.LocalDensity.current) { 480.dp.roundToPx() }) .52f else 1f))
                    else if (!scoutOpen && !immersive) CameraControls(
                        mode, stage, audio, granted(Manifest.permission.CAMERA), plan?.output?.fps != 0,
                        ::select, ::trigger, { arm(false); optionsVisible = true }, {
                            if (audio) audio = false
                            else if (granted(Manifest.permission.RECORD_AUDIO)) audio = true
                            else microphone.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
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
                    Action("Automatic quality", Glyph.Retry, false) { choose(preferredId, 0) }
                    Action("Done") { optionsVisible = false }
                }
            }
        }
    }

    private val idle get() = stage == Stage.CLOSED || stage == Stage.READY
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("video", mode == Mode.VIDEO)
        super.onSaveInstanceState(outState)
    }

    private fun granted(name: String) = checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

    private fun select(value: Mode) {
        if (value == mode) return
        mode = value
        option = 0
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
        chosenLight = null
        scoutOpen = false
        waitingSince = 0L
        gyro.setActive(false)
        motion.clear()
        preview.removeCallbacks(retryOpen)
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
    }

    private fun connect() {
        if (!foreground || engine != null || !preview.isAvailable) return
        if (!granted(Manifest.permission.CAMERA)) return unavailable("Camera permission required")
        if (!granted(Manifest.permission.RECORD_AUDIO)) audio = false
        val texture = preview.surfaceTexture ?: return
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
        lateinit var current: CaptureEngine
        current = CaptureEngine(applicationContext, mode, preferredId, profile, analysisEnabled = { !recreate }) { next, config, error, file ->
            runOnUiThread {
                if (file != null) sceneContext?.let { reference ->
                    runCatching { CaptureSceneContext.save(file, reference) }
                        .onFailure { Toast.makeText(applicationContext, "Capture saved; scene reference could not be saved.", Toast.LENGTH_SHORT).show() }
                }
                if (engine === current && foreground) {
                    stage = next
                    analysisAvailable = current.analysisAvailable
                    recordingNotice = current.recordingNotice
                    plan = config
                    fitPreview()
                    if (next == Stage.CLOSED) {
                        engine = null
                        if (file != null) openLibrary(file) else unavailable(error ?: "Capture unavailable")
                    } else if (next == Stage.READY && config != null) {
                        coachHint = coach?.let { "Ready when you are. " + it.movement }.orEmpty()
                        val f = config.output
                        if (intent.getBooleanExtra("recreate", false)) { intent.removeExtra("recreate"); recreate = true; memoryVisible = true; memory.show() }
                        status = error ?: if (experience() != Experience.PRO) "Camera ready" else "${f.width} × ${f.height}" +
                            if (mode == Mode.VIDEO) "   ·   ${f.fps} fps target" else "   ·   JPEG"
                    } else if (next == Stage.RECORDING) {
                        yaw=0f
                        tilt=0f
                        started = SystemClock.elapsedRealtime()
                        recordingNotice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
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
        engine = current
        current.open(texture, (preview.display?.rotation ?: 0) * 90, option)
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
                stage = if (mode == Mode.PHOTO) Stage.SAVING else Stage.STARTING
                status = if (mode == Mode.PHOTO) "Saving photo…" else "Starting video…"
                engine?.shutter(audio)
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
        listOf(Sensor.TYPE_GRAVITY,Sensor.TYPE_GYROSCOPE).forEach { type ->
            sensors.getDefaultSensor(type)?.let { sensors.registerListener(orientation,it,SensorManager.SENSOR_DELAY_UI) }
        }
        VisualAnalysisRuntime.pipeline.start()
        connect()
    }

    override fun onPause() {
        VisualAnalysisRuntime.pipeline.stop()
        exitRecreate()
        foreground = false
        sensors.unregisterListener(orientation)
        disconnect()
        super.onPause()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) = connect()
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = Unit
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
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
        memory.close()
        super.onDestroy()
    }
    private fun exitRecreate() {
        recreate = false
        memory.hide()
        memoryVisible = false

    }
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        disconnect()
        CaptureQueue.worker.post { texture.release() }
        return false
    }
}
