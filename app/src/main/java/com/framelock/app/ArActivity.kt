package com.framelock.app

import androidx.core.content.edit
import android.Manifest

import android.content.Intent
import com.framelock.app.capture.CaptureActivity
import com.framelock.app.capture.CaptureQueue
import com.framelock.app.memory.RecreatePanel
import com.framelock.app.memory.copyReference
import com.framelock.core.model.FrameContext
import android.content.pm.PackageManager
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
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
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
import com.framelock.app.ar.measuredPose6
import com.framelock.app.ar.imageCalibration
import com.framelock.app.vision.VisualAnalysisRuntime
import com.google.ar.core.LightEstimate
import com.framelock.app.ar.gl.*
import com.framelock.app.vision.Observation
import com.framelock.core.model.GuidanceLevel
import com.framelock.core.model.ShotType
import com.framelock.core.model.TakeReview
import com.framelock.core.model.RuleVerdict
import com.framelock.app.ShootingSession.mode
import java.util.Locale
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.ui.*
import androidx.compose.ui.platform.ComposeView

class ArActivity : ComponentActivity() {
    private val benchmark = com.framelock.app.vision.BenchmarkPanel(this)
    private val live = ArCorePoseSource()
    private val analysisSource = ArCoreAnalysisSource(VisualAnalysisRuntime.pipeline)
    private val gyro by lazy { GyroRecorder(this) { coordinator.onMotionSample(it) } }
    private var active: PoseSource? = null
    private val sourceKind get() = takeSource(cameraReady && active === live, active is ReplayPoseSource, testActors)
    private var sourceGeneration = 0L
    @Volatile private var arFrames = 0L
    private var replayLabel by mutableStateOf("Replay")
    private var library = emptyMap<String, ShotType>()
    private lateinit var shotPanel: ShotPanelView
    private val liveChecks = LiveShotPanel()
    private val practiceProgress = PracticeProgress()
    private var practiceComplete = false
    private var nextPracticeCheck = 0L
    private var buttons by mutableStateOf(TakeButtons(false, false, false, false))
    private var startEnabled by mutableStateOf(false)
    private var masterEnabled by mutableStateOf(false)
    private var replayEnabled by mutableStateOf(false)
    private var setupOpen by mutableStateOf(false)
    private var showPlacement by mutableStateOf(true)
    private var arGhostOn by mutableStateOf(false)
    @Volatile private var arGhost:com.framelock.app.ghost.PersonGhostController?=null
    private val ghostAnchors=com.framelock.app.ghost.ArGhostAnchors()
    private var nextGhostFrame=0L
    private var nextGhostProjection=0L

    private fun closeArGhost() {
        arGhost?.let { it.close(); content.removeView(it.view) }
        arGhost=null
        arGhostOn=false
        preview?.queueEvent { ghostAnchors.clear() }
    }

    private fun toggleArGhost() {
        if(arGhostOn) { closeArGhost(); return }
        val shot=coordinator.currentShot()
        val controller=com.framelock.app.ghost.PersonGhostController(this,shot.shotTypeId,shot.legalSide,true)
        if(!controller.setActive(true)) {
            Toast.makeText(this,controller.status,Toast.LENGTH_SHORT).show(); controller.close(); return
        }
        arGhost=controller; arGhostOn=true
        content.addView(controller.view,1,FrameLayout.LayoutParams(-1,-1))
    }
    private var hint by mutableStateOf("")
    private var timer by mutableStateOf("")
    private val tick = object : Runnable {
        override fun run() {
            if (!recording) return
            val elapsed = SystemClock.elapsedRealtime() - ShootingSession.startedAt
            if (BuildConfig.DEBUG && elapsed >= 1000) logTake("recording")
            timer = "● REC   ${timerText(elapsed)}   ·   Motion data only"
            content.postDelayed(this, 1000 - elapsed % 1000)
        }
    }
    private val capabilities = ArCapabilities()
    private var reviewDialog: androidx.activity.ComponentDialog? = null
    private val recording get() = coordinator.recordingShotNumber.value != null
    private var actorText by mutableStateOf("Starting AR…")
    private var displayedActors: ActorPositions? = null
    private var nextActorDisplayMs = 0L
    private var nextLightMs = 0L
    private lateinit var content: FrameLayout
    private var status by mutableStateOf("Starting AR…")
    private var illustratedShotId by mutableStateOf("")
    private var preview: GLSurfaceView? = null
    private var requested = false
    private var running = false
    private var nextDisplayMs = 0L
    private var warningLabel by mutableStateOf("Starting AR…")
    private lateinit var memory: RecreatePanel
    @Volatile private var recreate = false
    private lateinit var guideControls: ComposeView
    private lateinit var guideHeader: ComposeView
    private var foreground = false
    private val waitForCapture = Runnable { startCamera() }
    private lateinit var miniMap: MiniMapView
    private var mapExpanded by mutableStateOf(false)
    private val border = GradientDrawable().apply { setColor(android.graphics.Color.TRANSPARENT) }
    private var warning by mutableStateOf<LineWarning?>(null)
    private var crossing = CrossingFeedback()
    private var haptics by mutableStateOf(true)
    private var scoutOpen by mutableStateOf(false)
    private var scoutHistory=com.framelock.app.vision.LightScout()
    private var scoutEpoch=""
    @Volatile private var scoutMarks:List<com.framelock.app.vision.SpatialLightMark> = emptyList()
    private var epoch by mutableStateOf("")
    private var recommendation by mutableStateOf<Observation?>(null)
    private var spatialHint by mutableStateOf("")
    private var progress by mutableStateOf<Float?>(null)
    private var origin: GuidePose? = null
    @Volatile private var masterEpoch: String? = null
    private var masterPose: GuidePose? = null
    @Volatile private var guidance: Route? = null
    @Volatile private var measured6: Pose6? = null
    @Volatile private var calibration:Calibration?=null
    private var locked6: Pose6? = null
    private var lockedBasis: SceneBasis? = null
    private val pacer = GhostPacer()
    private var pacerMode by mutableStateOf(PacerMode.BEGINNER)
    private var pacerSeconds by mutableIntStateOf(6)
    private var pathScale by mutableStateOf(1.0)
    private var pacerProgress by mutableStateOf<Float?>(null)
    private var pacerDetails by mutableStateOf("")
    private var pacerAvailable by mutableStateOf(false)
    private var pacerEnabled by mutableStateOf(false)
    private lateinit var collar:DockCollarView
    private lateinit var subjectOverlay:com.framelock.app.vision.SubjectGeometryView
    private var dockDiagnostics by mutableStateOf("")
    private val guidanceArbiter=GuidanceArbiter()
    private var faceProbe:com.framelock.app.vision.ArFaceProbe?=null

    @Volatile private var displayRoll:Double?=null
    private val travel=Travel()
    private var sweep by mutableIntStateOf(90)
    private fun resetScout() {
        scoutOpen=false
        scoutHistory=com.framelock.app.vision.LightScout()
        scoutEpoch=session.frameMemorySessionId
        scoutMarks=emptyList()
        miniMap.lightMarks=emptyList()
    }
    private fun clearRoute() {
        travel.clear()
        miniMap.route=null
        origin = null
        guidance = null
        progress = null
        recommendation = null
        spatialHint = ""
        guidanceArbiter.reset()
        pacer.reset()
        pacerProgress=null
        pacerDetails=""
        pacerEnabled=false
        pacerAvailable=false
        if(::collar.isInitialized) collar.error=null
        if(::subjectOverlay.isInitialized) subjectOverlay.update(null,null)
        dockDiagnostics=""
        faceProbe?.enabled=false
    }

    private fun direct(pose: CameraPose) {
        if(scoutEpoch!=session.frameMemorySessionId) resetScout()
        if (epoch != session.frameMemorySessionId || pose.trackingState != TrackingState.TRACKING) {
            clearRoute()
            epoch = session.frameMemorySessionId
            if (pose.trackingState != TrackingState.TRACKING) {
                if(scoutOpen || scoutMarks.isNotEmpty()) resetScout()
                spatialHint = "Move slowly over a textured, well-lit floor."
                return
            }
        }
        val now = pose.guide()
        val anchors = actors.floorAnchors
        val basis=anchors?.let { a -> a.b?.let { b -> SceneBasis.fromActors(a.a.vector(),b.vector()) }
            ?: locked6?.let { SceneBasis.fromSubject(a.a.vector(),it.rotation) } }
        if (targetReferenceMoved(basis)) {
            masterEpoch=null
            clearRoute()
            spatialHint="Scene marks moved. Confirm the starting position again."
            return
        }
        val shot = coordinator.currentShot()
        val lock = coordinator.lockedSpotForShot(shot.shotNumber)
        val saved = memory.spatialTarget(epoch)?.takeIf { recreate }?.let {
            val angle = com.framelock.app.ar.cameraAngles(it.quaternion.map(Double::toFloat).toFloatArray(),now.yaw)
            GuidePose(it.position[0],it.position[1],it.position[2],angle.yawRad,angle.pitchRad)
        }
        val target = if (recreate) saved else recommendation?.takeIf { it.epoch==epoch }?.pose
        if (target == null && (recreate || !validLock(masterEpoch,epoch,true) || lock == null || anchors == null || actors.positions.refining)) {
            travel.clear()
            miniMap.route=null
            guidance = null
            progress = null
            collar.error=null
            subjectOverlay.update(null,null)
            pacerAvailable=false
            pacerEnabled=false
            pacer.reset()
            pacerProgress=null
            pacerDetails=""
            dockDiagnostics=""
            faceProbe?.enabled=false
            spatialHint = when {
                recreate -> ""
                actors.positions.refining -> "Move slowly until the floor mark settles."
                anchors == null -> "Tap the floor at your subject’s feet."
                else -> "Confirm your starting position."
            }
            return
        }
        val start = origin ?: (if (target == null) masterPose ?: now else now).copy(x=if (target == null) lock!!.x else now.x,z=if (target == null) lock!!.z else now.z).also { origin = it }
        val swept=travel.add(now,anchors?.a?.position,start)
        val next = route(if (target == null) shot.shotTypeId else "reference",start,now,anchors?.a?.position,target,
            Math.toRadians(sweep.toDouble()),swept,pathScale)?.copy(traveled=travel.snapshot())
        val checked=if (shot.shotTypeId=="tilt" && target==null && kotlin.math.abs(displayRoll ?: 1.0)>.09)
            next?.copy(aligned=false,deviating=true,hint="Keep the phone level while tilting") else next
        val current=measured6?.takeIf { it.frame==epoch && it.tracked && kotlin.math.abs(it.timestampNs/1_000_000-pose.timestampMs)<=100 }
        val rig=checked?.let { r ->
            val moving=shot.shotTypeId in setOf("dolly","dolly_in","dolly_out","push_in","pull_out","arc","orbit","tracking","truck","pedestal","pan","tilt","whip_pan")
            pacerAvailable=moving && target==null && r.opticalPath.size>=2 && current!=null
            val path=if(pacerAvailable) CinematicPath(r.opticalPath.map { it.spatial() }) else null
            val subjectDistance=anchors?.let { kotlin.math.hypot(now.x-it.a.position.x,now.z-it.a.position.z) }
            val tolerance=corridorRadius(current?.uncertaintyM,subjectDistance,session.depthEnabled)
            val paced=if(pacerEnabled && path!=null && current!=null)
                pacer.update(path,current,r.progress,pacerMode,pacerSeconds.toDouble(),tolerance) else null
            pacerProgress=paced?.fraction?.toFloat()
            pacerDetails=paced?.let {
                val speed=it.desiredSpeedMps?.let { value -> String.format(Locale.US," · target %.2f m/s",value) }.orEmpty()
                String.format(Locale.US,"Gate %.0f%% · observed %.0f%% · lateral %.2f m",it.fraction*100,it.observedFraction*100,it.crossTrackM)+speed
            }.orEmpty()
            val goal=paced?.target ?: r.goal.spatial()
            val referenceOrientation=when {
                recreate -> memory.spatialTarget(epoch)?.quaternion?.let { q -> Quaternion(q[0],q[1],q[2],q[3]).normalized() }
                !moving && shot.shotTypeId !in setOf("pan","tilt","whip_pan") && target==null -> locked6?.rotation
                else -> null
            }
            val final=goal.copy(rotation=referenceOrientation ?: goal.rotation,frame=epoch)
            val error=current?.let { dockError(final,it) }
            val subject=anchors?.let { if(it.b==null) it.a.vector() else (it.a.vector()+it.b.vector())*.5 }
            val sight=subject?.let { Vector3(it.x,final.position.y,it.z) } // explicit height of the locked camera, not facial geometry
            val correction=paced?.cue ?: if(r.progress>=.98 || r.goal.distance(now)<.25) error?.correction() else null
            r.copy(rig=final,subjectTarget=sight,sceneAnchors=listOfNotNull(anchors?.a?.vector(),anchors?.b?.vector()),aligned=error?.verified==true,
                deviating=paced?.let { it.alignment!=PathAlignment.FOLLOWING } ?: r.deviating,
                hint=correction ?: if(r.aligned) "Close to target · precision unverified" else r.hint,
                corridorRadius=tolerance,pacerFraction=paced?.fraction)
        }
        miniMap.route=rig
        guidance = rig
        val error=rig?.rig?.let { targetPose -> current?.let { dockError(targetPose,it) } }
        collar.error=error?.takeIf { it.local.length()<.40 && !recreate }
        val visual=com.framelock.app.vision.guideFor(shot.shotTypeId)
        val faceRequired=visual.shape in setOf(com.framelock.app.vision.Shape.FACE,com.framelock.app.vision.Shape.PORTRAIT,com.framelock.app.vision.Shape.BODY)
        val subjectActive=faceRequired && error!=null && error.local.length()<.4 && !recreate
        faceProbe?.enabled=subjectActive
        val fullBody=visual.shape==com.framelock.app.vision.Shape.BODY
        faceProbe?.bodyEnabled=subjectActive && (fullBody || visual.shape==com.framelock.app.vision.Shape.PORTRAIT)
        val subjectEvidence=faceProbe?.latest?.takeIf { subjectActive && it.epoch==epoch && current!=null &&
            current.timestampNs-it.timestampNs in 0..1_500_000_000L }
        val targetRegion=(if(fullBody) com.framelock.app.vision.targetBodyRegion(visual)
            else com.framelock.app.vision.targetFaceRegion(visual)).takeIf { subjectActive }
        subjectOverlay.update(subjectEvidence?.geometry,targetRegion,subjectEvidence?.body,fullBody)
        val measuredRegion=if(fullBody) subjectEvidence?.body?.fullBounds else subjectEvidence?.geometry?.bounds
        val composition=com.framelock.app.vision.subjectAlignment(measuredRegion,targetRegion)
        val readiness=rigReadiness(error,compositionRequired=faceRequired,compositionAligned=composition)
        dockDiagnostics=error?.let {
            String.format(Locale.US,"Estimated Δ %.2f m · yaw %.0f° · pitch %.0f° · roll %.0f° · %s",
                it.local.length(),Math.toDegrees(it.yawRad),Math.toDegrees(it.pitchRad),Math.toDegrees(it.rollRad),
                readiness.name.lowercase().replace('_',' ')) +
                (" · "+precisionProfile(current!=null,anchors!=null,session.depthEnabled,gyro.registration!="unavailable").name.lowercase().replace('_',' ')) +
                (calibration?.let { intrinsics -> String.format(Locale.US," · image VFOV %.0f°",Math.toDegrees(intrinsics.verticalFov())) } ?: "") +
                (basis?.let { reference -> current?.let { measured ->
                    val p=reference.local(measured.position)
                    String.format(Locale.US," · subject frame %.2f, %.2f, %.2f m",p.x,p.y,p.z)
                } } ?: "")
        }.orEmpty()
        progress = rig?.progress?.toFloat()
        val cue=visualCue(current!=null,error,faceRequired,composition,
            rig?.hint?.takeIf { !pacerEnabled && rig.progress>=.98 })
        val primary=if(pacerEnabled && rig?.pacerFraction!=null && error!=null)
            VisualCue(VisualState.POSITION,rig.hint) else if(rig!=null && rig.progress<.98 && error!=null)
            VisualCue(VisualState.POSITION,rig.hint) else cue
        val supportedCue=if(faceRequired && !com.framelock.app.vision.NativeVision.supported &&
            primary.state==VisualState.EVIDENCE_MISSING) VisualCue(VisualState.EVIDENCE_MISSING,"Subject guide · landmark measurement unavailable") else primary
        spatialHint=guidanceArbiter.update(supportedCue,pose.timestampMs).message
        if(faceRequired && subjectEvidence?.geometry!=null) faceDepth?.takeIf { it.first==faceProbe?.latest?.timestampNs }?.let {
            spatialHint+=" · Face area ~%.2f m".format(it.second)
        }
    }

    private fun targetReferenceMoved(basis:SceneBasis?):Boolean {
        val locked=lockedBasis ?: return false
        if(masterEpoch!=epoch || basis==null) return false
        return (basis.origin-locked.origin).length()>.15 || basis.right.dot(locked.right)<.98
    }

    private var currentPose: CameraPose? = null
    private val clip by lazy { com.framelock.app.capture.ArClip(applicationContext) }
    private var saveClip by mutableStateOf(false)
    private var filming by mutableStateOf(false)
    private val faceDepthReader=com.framelock.app.ar.CentreDepthReader()
    @Volatile private var faceDepth:Pair<Long,Double>?=null
    private var currentDepth: MeasuredDistance? = null
    private var cameraReady = false
    private val poseTimeout = Runnable {
        currentPose = null
        clearRoute()
        resetScout()
        masterEpoch = null
        shotPanel.showLight(AmbientLight.UNAVAILABLE)
        status = "Waiting for camera pose…"
        updateWarning()
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!it) leaveAr("Camera access is needed for AR.")
        else if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) startCamera()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        haptics = getSharedPreferences("creative", 0).getBoolean("haptics", true)
        try {
            val entries = AssetShotLibrary.load(assets)
            library = entries.associateBy { it.id }
            val count = entries.size
            Log.i("FrameLock", "Shot library entries: $count")
            check(count == 71) { "Expected 71 entries, found $count" }
        } catch (e: Exception) {
            Toast.makeText(this@ArActivity, "Shot library error: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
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
        content.foreground = border
        miniMap = MiniMapView(this)
        subjectOverlay=com.framelock.app.vision.SubjectGeometryView(this)
        content.addView(subjectOverlay,FrameLayout.LayoutParams(-1,-1))
        collar=DockCollarView(this)
        val collarSize=(220*resources.displayMetrics.density).toInt()
        content.addView(collar,FrameLayout.LayoutParams(collarSize,collarSize,Gravity.CENTER))
        shotPanel = ShotPanelView(content)
        guideHeader = ComposeView(this).apply {
            setContent {
                Column(Modifier.fillMaxWidth().glass(22.dp, true).padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!buttons.stop) RoundAction(Glyph.Back, "Back") { finish() }
                        Box(Modifier.weight(1f)) { Label(warningLabel, androidx.compose.ui.graphics.Color(warning?.color ?: LineWarning.GREY.color)) }
                        if (!buttons.stop) {
                            RoundAction(Glyph.Mark, "Recreate") {
                                if (cameraReady) { closeArGhost(); enterRecreate() } else Toast.makeText(this@ArActivity, "Open Frame Memory from Create for visual matching.", Toast.LENGTH_SHORT).show()
                            }
                            if(com.framelock.app.ghost.slotsFor(illustratedShotId).isNotEmpty() && cameraReady)
                                RoundAction(Glyph.Mark,"Person Ghost",arGhostOn) { toggleArGhost() }
                            RoundAction(Glyph.Camera, "Photo or video") { val shot = coordinator.currentShot()
                                val entry = library[shot.shotTypeId]
                                val locked = coordinator.lockedSpotForShot(shot.shotNumber) != null
                                val cue = (entry?.name ?: shot.title) + if (locked) " · Starting position locked" else " · Position not locked"
                                startActivity(Intent(this@ArActivity, CaptureActivity::class.java)
                                    .putExtra("coachShot",shot.shotTypeId)
                                    .putExtra(com.framelock.app.capture.CaptureSceneContext.EXTRA,
                                        com.framelock.app.capture.CaptureSceneContext(
                                            coordinator.scenePlan.value.sceneId, shot, coordinator.sceneSetup.value,
                                            coordinator.lockedSpotForShot(shot.shotNumber),
                                            masterPose?.yaw, masterPose?.pitch, "AR rehearsal").encode())
                                    .putExtra("framingCue", cue + "\n" + (entry?.let { recipe(it).prepare } ?: ""))) }
                        }
                    }
                    if(arGhostOn) arGhost?.let { ghost ->
                        Body(ghost.status,Paper)
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.weight(1f)) { Action("Clear",primary=false) { ghost.clear() } }
                            ghost.slotRoles.forEach { role ->
                                Box(Modifier.weight(1f)) { Action("Replace $role",primary=false) { ghost.replace(role) } }
                            }
                        }
                    }
                    if (experience() == Experience.PRO) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Body(status) }
                            RoundAction(Glyph.Mark,if(mapExpanded) "Collapse scene" else "Expand scene",mapExpanded) { mapExpanded=!mapExpanded }
                        }
                        AndroidView({ miniMap },Modifier.fillMaxWidth().height(if(mapExpanded) 245.dp else 115.dp).glass(18.dp))
                        if(mapExpanded) Action("Recenter scene",primary=false) { miniMap.recenter() }
                    }
                    if(experience()==Experience.PRO && dockDiagnostics.isNotBlank()) Body(dockDiagnostics)
                    if(experience()==Experience.PRO && pacerDetails.isNotBlank()) Body(pacerDetails)
                    if (status.startsWith("AR unavailable") || status.contains("denied") || currentPose?.trackingState == TrackingState.PAUSED) {
                        if (experience() != Experience.PRO && currentPose == null) Body(status)
                        Label("Illustrated rehearsal · Camera opens Photo / Video", Lime)
                        val id = illustratedShotId
                        key(id) {
                            val visual=library[id]?.let { com.framelock.app.vision.visualRecipe(it) }
                            if (visual?.spatialInstruction==true) AndroidView({ HolographicPreviewView(it,id,visual) }, Modifier.fillMaxWidth().height(145.dp))
                            else AndroidView({ ShotIllustrationView(it,id) }, Modifier.fillMaxWidth().height(98.dp))
                        }
                    }
                }
            }
        }
        content.addView(guideHeader, FrameLayout.LayoutParams(-1, -2))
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
        if(arGhostOn) closeArGhost()
        clearRoute()
        crossing = CrossingFeedback()
        val shot = coordinator.currentShot()
        illustratedShotId = shot.shotTypeId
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
        content.removeCallbacks(tick)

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
        if (!startEnabled || recording) return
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
            Toast.makeText(this@ArActivity, "Cannot start. Check actors and lock the shot.", Toast.LENGTH_SHORT).show()
            updateWarning()
            return
        }
        if(pacerEnabled && sourceKind==TakeSource.LIVE) {
            pacer.reset()
            pacerProgress=0f
        }
        gyro.setActive(needsGyro(sourceKind, recording = true, liveShot = false), retry = true)
        if(saveClip && active===live && cameraReady) {
            filming=clip.start(session.activeSession)
            if(!filming) Toast.makeText(this,"AR video unavailable. Tracking only.",Toast.LENGTH_LONG).show()
        }
        saveClip=false
        logTake("startTakeRecording")
        ShootingSession.timeline = TakeTimeline()
        practiceProgress.reset()
        practiceComplete = false
        nextPracticeCheck = 0L
        setupOpen = false
        showTimer()
        updateWarning()
    }

    private fun stopTake(reason: String) {
        if (!recording) return
        if(filming) { filming=false;clip.stop() }
        logTake("stopTakeAndAnalyze reason=$reason")
        if (active is ReplayPoseSource) {
            replayLabel = "Replay"
            switchSource(null)
        }
        val review = coordinator.stopTakeAndAnalyze(emptyList())
        pacerEnabled=false
        pacer.reset()
        pacerProgress=null
        pacerDetails=""
        content.removeCallbacks(tick)
        timer = ""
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
        val locked = coordinator.lockedSpotForShot(coordinator.currentShot().shotNumber) != null &&
            (active !== live || validLock(masterEpoch,epoch,currentPose?.trackingState == TrackingState.TRACKING))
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
        if (hint != message) speak(message)
        hint = message
        this.buttons = buttons
        startEnabled = buttons.start && sourceKind != TakeSource.NONE && currentPose != null
        replayEnabled = active is ReplayPoseSource || (testActors && !recording)
        masterEnabled = !recording && tracking == TrackingState.TRACKING && mode.ready(coordinator.sceneSetup.value)
        if (!locked || tracking != TrackingState.TRACKING) shotPanel.clearChecks()
        val entry = library[coordinator.currentShot().shotTypeId]
        gyro.setActive(ShootingSession.review == null &&
            needsGyro(sourceKind, recording, entry?.guidanceLevel == GuidanceLevel.LIVE))
        val evaluation = coordinator.liveEvaluation.value.takeIf { entry?.guidanceLevel == GuidanceLevel.LIVE && locked }
        val next = crossing.update(lineWarning(evaluation?.state, tracking),
            currentPose?.timestampMs, evaluation?.signedDistanceMeters)
        miniMap.update(actors.positions, currentPose, evaluation?.legalSide, next, mode == SubjectMode.SINGLE)
        val label = if (experience() == Experience.PRO) { if (mode == SubjectMode.SINGLE) "Single subject · No action line" else next.label } else if (tracking != TrackingState.TRACKING) "Finding the scene" else if (mode == SubjectMode.SINGLE) "Practice your shot" else when(next) { LineWarning.RED -> "Return to the original side"; LineWarning.AMBER -> "Stay on this side"; LineWarning.GREEN -> "Good shooting side"; else -> "Choose a starting position" }
        if (warningLabel != label) warningLabel = label
        if (warning == next) return
        warning = next
        border.setStroke((6 * resources.displayMetrics.density).toInt(), next.color)

        if (haptics && crossing.vibrate) {
            getSystemService(Vibrator::class.java)?.vibrate(
                VibrationEffect.createOneShot(65L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun resetSetup(next: SubjectMode) {
        replayLabel = "Replay"
        ShootingSession.reset(library, next)
        switchSource(if (cameraReady) live else null)
        bindShot()
        if (cameraReady || (!status.startsWith("AR unavailable") && !status.contains("denied"))) {
            status = "Waiting for camera pose…"
        }
        displayedActors = null
        displayActors()
    }

    private fun addActorControls() {
        setupOpen = coordinator.lockedSpots.value.isEmpty()
        guideControls = ComposeView(this).apply {
            setContent {
                if (scoutOpen) ScoutDialog(epoch,session.frameMemoryCameraId,{ scoutOpen=false },
                    history=scoutHistory,currentTimestamp={ measured6?.takeIf { it.tracked && it.frame==epoch }?.timestampNs },
                    onMarks={ marks ->
                        val valid=marks.filter { it.epoch==session.frameMemorySessionId }
                        scoutMarks=valid
                        miniMap.lightMarks=valid
                    }) {
                    travel.clear()
                    recommendation = it
                    origin = null
                }
                if (!scoutOpen) Column(Modifier.fillMaxWidth().glass(22.dp, true).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shotPanel.Content(buttons) { delta ->
                        if (coordinator.selectShot(coordinator.activeShotIndex.value + delta)) bindShot()
                    }
                    if (setupOpen) Setup()

                    if (timer.isNotEmpty()) Label(if(filming) "REC  ·  $timer" else timer,Coral)
                    if(startEnabled && !recording && cameraReady && active===live)
                        Action(if(saveClip) "Silent AR video on · tap to disable" else "Include silent AR video", primary=false) { saveClip=!saveClip }
                    Body(if (warning == LineWarning.RED) "Return to the original side" else spatialHint.ifBlank { hint },Paper)
                    progress?.let { Meter(it) }
                    if (pacerAvailable && !recording) {
                        if (!pacerEnabled) {
                            Action("Movement size · ${(pathScale*100).toInt()}%",primary=false) {
                                pathScale=if(pathScale<=.25) 1.0 else pathScale-.25
                                travel.clear()
                            }
                            Action("Pacing · ${pacerMode.title}", primary=false) {
                                pacerMode=PacerMode.entries[(pacerMode.ordinal+1)%PacerMode.entries.size]
                            }
                            if(pacerMode in setOf(PacerMode.FIXED,PacerMode.EASED,PacerMode.BEGINNER)) {
                                Action("Duration · ${pacerSeconds}s",primary=false) { pacerSeconds=if(pacerSeconds>=12) 4 else pacerSeconds+2 }
                            }
                        }
                        Action(if(pacerEnabled) "Stop rehearsal" else "Follow the moving gate", primary=false) {
                            pacerEnabled=!pacerEnabled
                            pacer.reset()
                            pacerProgress=null
                            pacerDetails=""
                        }
                    }
                    if(pacerEnabled && pacerMode==PacerMode.MANUAL) Action("Advance gate",primary=false) { pacer.step() }
                    if(pacerEnabled) pacerProgress?.let { Meter(it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (buttons.reset && epoch.isNotEmpty()) RoundAction(Glyph.Mark,"LightScout", recommendation!=null) {
                            scoutOpen = true
                        }
                        if (buttons.reset) RoundAction(Glyph.Settings, "Setup", setupOpen) { setupOpen = !setupOpen }
                        if (BuildConfig.DEBUG && experience() == Experience.PRO && replayEnabled) {
                            Box(Modifier.weight(1f)) {
                                Action(replayLabel, primary = false) {
                                    if (active is ReplayPoseSource) finishReplay("Replay stopped") else chooseReplay()
                                }
                            }
                        }
                        Box(Modifier.weight(1f)) {
                            if (buttons.stop) Action("Stop take", Glyph.Stop) { if (recording) stopTake("button") }
                            else Action("Start take", Glyph.Play, enabled = startEnabled, onClick = ::startTake)
                        }
                    }
                }
            }
        }
        content.addView(guideControls, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        displayActors()
    }

    @Composable
    private fun Setup() {
        var selectedMode by remember { mutableStateOf(mode) }
        var confirm by remember { mutableStateOf<SubjectMode?>(null) }
        var resetCount by remember { mutableIntStateOf(0) }
        fun change(choice: SubjectMode) {
            resetSetup(choice)
            selectedMode = choice
            resetCount++
            confirm = null
        }
        Column(Modifier.heightIn(max = 208.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubjectMode.values().forEach { choice ->
                    Box(Modifier.weight(1f)) {
                        Action(choice.title, primary = choice == selectedMode, enabled = choice == SubjectMode.DIALOGUE || library.isNotEmpty()) {
                            if (choice != mode && !recording) {
                                if (actors.positions.a == null && coordinator.reviewsByShot.value.isEmpty()) change(choice) else confirm = choice
                            }
                        }
                    }
                }
            }
            if (coordinator.currentShot().shotTypeId=="arc") {
                Action("Orbit · $sweep°",Glyph.Next,false) {
                    sweep=when(sweep){90->180;180->360;else->90}
                    clearRoute()
                }
            }
            Body(actorText, Paper)
            Action(if (experience() != Experience.PRO) "Confirm starting position" else if (selectedMode == SubjectMode.SINGLE) "Lock camera position" else "Lock from master",
                Glyph.Lock, enabled = masterEnabled) {
                when (coordinator.lockAllFromMaster()) {
                    is LockResult.Locked, is LockResult.LockedWithoutAxis -> {
                        clearRoute()
                        masterEpoch = epoch
                        masterPose = currentPose?.guide()
                        locked6=measured6?.takeIf { it.frame==epoch && it.tracked }
                        lockedBasis=actors.floorAnchors?.let { a -> a.b?.let { b -> SceneBasis.fromActors(a.a.vector(),b.vector()) }
                            ?: locked6?.let { SceneBasis.fromSubject(a.a.vector(),it.rotation) } }
                        setupOpen = false
                        currentPose?.let(::evaluatePose)
                        updateWarning()
                    }
                    LockResult.TooCloseToLine -> Toast.makeText(this@ArActivity, "Move more than 25 cm from the line.", Toast.LENGTH_SHORT).show()
                    else -> Toast.makeText(this@ArActivity, "Check actors and tracking.", Toast.LENGTH_SHORT).show()
                }
            }
            key(resetCount) {
                listOf("A", "B").take(if (selectedMode == SubjectMode.SINGLE) 1 else 2).forEach { actor ->
                    var standing by remember { mutableStateOf(if (actor == "A") ShootingSession.standingA else ShootingSession.standingB) }
                    Action("$actor · " + if (standing) "Standing" else "Sitting", primary = false) {
                        standing = !standing
                        if (actor == "A") ShootingSession.standingA = standing else ShootingSession.standingB = standing
                    }
                }
            }
            Action(if(showPlacement) "Suggested subject outline · On" else "Suggested subject outline · Off",primary=false) {
                showPlacement=!showPlacement
            }
            Action(if (haptics) "Crossing vibration on" else "Crossing vibration off", primary = false) {
                haptics = !haptics
                getSharedPreferences("creative", 0).edit { putBoolean("haptics", haptics) }
            }
            Action("Reset marks", Glyph.Retry, false) { confirm = mode }
            if (experience() == Experience.PRO) {
                if (BuildConfig.DEBUG) {
                    Action(if (selectedMode == SubjectMode.SINGLE) "Test subject" else "Test actors", primary = false) {
                        testActors = true
                        replayLabel = "Replay"
                        switchSource(null)
                        actors.placeTestActors()
                        displayActors()
                        stageReplay()
                    }
                    var report by remember { mutableStateOf(false) }
                    Action("ARCore capabilities", primary = false) { report = !report }
                    if (report) Body(capabilities.summary())
                }
                Action("Eyeline benchmark", primary = false) { if (!recording) benchmark.show() }
            }
        }
        confirm?.let { choice ->
            androidx.compose.ui.window.Dialog({ confirm = null }) {
                Pane(choice.title) {
                    Body("Clear the current marks, locks and in-memory take reviews?")
                    Action("Continue") { change(choice) }
                    Action("Cancel", primary = false) { confirm = null }
                }
            }
        }
    }
    private fun displayActors() {
        val positions = actors.positions
        if (positions == displayedActors) return
        displayedActors = positions
        updateWarning()
        actorText = if (experience() == Experience.PRO) mode.placement(positions) else when {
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
            if (active === live) direct(pose)
            nextDisplayMs = now + 100
            status = String.format(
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
        studioDialog("Replay poses") { dismiss ->
            Action("Good walk") { dismiss(); startReplay("table_walk_good.csv", record) }
            Action("Crossing walk", primary = false) { dismiss(); startReplay("table_walk_cross.csv", record) }
            Action("Cancel", primary = false, onClick = dismiss)
        }
    }
    private fun startReplay(file: String, record: Boolean) {
        replayLabel = "Stop replay"
        switchSource(ReplayPoseSource(
            lifecycleScope,
            openCsv = { assets.open(file).bufferedReader() },
            onFinished = ::finishReplay
        ), recordReplay = record)
    }

    private fun finishReplay(message: String) {
        replayLabel = "Replay"
        status = message
        if (recording) stopTake("replay") else {
            switchSource(if (cameraReady && !testActors) live else null)
            if (testActors) stageReplay()
        }
    }

    private var speech: android.speech.tts.TextToSpeech? = null
    private var voiceReady = false

    private fun speak(instruction: String) {
        if (voiceReady && instruction.isNotBlank()) {
            speech?.speak(instruction, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "practice")
        }
    }

    private fun startVoice() {
        if (!getSharedPreferences("creative", 0).getBoolean("voice", false)) return
        speech = android.speech.tts.TextToSpeech(this) { code ->
            val engine = speech ?: return@TextToSpeech
            val local = if (code == android.speech.tts.TextToSpeech.SUCCESS)
                engine.voices?.firstOrNull { !it.isNetworkConnectionRequired && it.locale.language == "en" } else null
            voiceReady = local != null && engine.setVoice(local) == android.speech.tts.TextToSpeech.SUCCESS
            if (voiceReady) speak(hint)
            else Toast.makeText(this, "Offline English voice unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (!testActors && !com.framelock.app.ar.checkArAvailability(this).canOpen) {
            showError(IllegalStateException("AR services unavailable"))
            return
        }
        startVoice()
        VisualAnalysisRuntime.pipeline.start()
        faceProbe=com.framelock.app.vision.ArFaceProbe(applicationContext).also { probe ->
            VisualAnalysisRuntime.faceProbe=probe::offer
        }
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
        if (running || isFinishing || isDestroyed || !foreground) return
        if (CaptureQueue.busy) {
            status = "Closing capture camera…"
            content.removeCallbacks(waitForCapture)
            content.postDelayed(waitForCapture, 100)
            return
        }
        try {
            if (!session.resume(this, capabilities::refresh)) {
                showError(IllegalStateException("AR services unavailable at session start"))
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
            val surface = object : GLSurfaceView(this@ArActivity) {
                private var tapPoint: android.graphics.PointF? = null
                init {
                    isClickable=true
                    contentDescription=context.getString(R.string.place_actor)
                }
                override fun onTouchEvent(event:MotionEvent):Boolean {
                    if(event.actionMasked==MotionEvent.ACTION_UP) {
                        tapPoint=android.graphics.PointF(event.x,event.y)
                        performClick()
                    }
                    return true
                }
                override fun performClick():Boolean {
                    super.performClick()
                    val point=tapPoint
                    tapPoint=null
                    if(!recreate) actors.tap(point?.x ?: width/2f,point?.y ?: height/2f)
                    return true
                }
            }
            surface.setEGLContextClientVersion(2)
            surface.setRenderer(PreviewRenderer(
                session,
                rotation = { surface.display?.rotation ?: 0 },
                onFrame = { frame ->
                    VisualAnalysisRuntime.epoch = session.frameMemorySessionId
                    if (BuildConfig.DEBUG) arFrames++
                    if (recreate) memory.trackingEpoch(session.frameMemorySessionId)
                    if (active === live && !recreate && arGhost==null) {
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
                    val right=frame.camera.displayOrientedPose.xAxis
                    displayRoll=right[1].toDouble().takeIf { it.isFinite() }
                    measured6=frame.measuredPose6(session.frameMemorySessionId)
                    val probe=faceProbe?.latest
                    val mark=probe?.center
                    faceDepth=if(session.depthEnabled && mark!=null && probe.epoch==session.frameMemorySessionId &&
                        frame.timestamp-probe.timestampNs in 0L..400_000_000L && measured6?.tracked==true)
                        faceDepthReader.read(frame,mark.x,mark.y)?.takeIf { (it.confidence ?: 0.0)>=.7 }
                            ?.let { probe.timestampNs to it.metres } else null
                    live.onFrame(frame, session.depthEnabled)
                    val now = SystemClock.elapsedRealtime()
                    val ghost=arGhost
                    if(ghost!=null && !recreate && now>=nextGhostProjection) {
                        nextGhostProjection=now+33
                        val pose=frame.measuredPose6(session.frameMemorySessionId)
                        val projection=FloatArray(16).also { frame.camera.getProjectionMatrix(it,0,.1f,30f) }
                        val depth=live.depth?.takeIf { (it.confidence ?: 0.0)>=.75 && it.metres>0 }?.metres
                        val context=pose?.let { com.framelock.app.ghost.GhostWorldFrame(it,projection,depth) }
                        val copy=if(context!=null && now>=nextGhostFrame && ghost.canCopyWorldFrame()) {
                            nextGhostFrame=now+250
                            runCatching { frame.copyReference(session.frameMemorySessionId,session.frameMemoryCameraId,surface.width,surface.height,null,480) }.getOrNull()
                        } else null
                        runOnUiThread {
                            if(arGhost===ghost) {
                                if(copy!=null && context!=null) ghost.offer(context,deferred=true) { copy().bitmap }
                            }
                        }
                    }
                    if (now >= nextLightMs) {
                        nextLightMs = now + 200
                        calibration=frame.imageCalibration()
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
                            if (hint != null) Toast.makeText(this@ArActivity, hint, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onError = { runOnUiThread { showError(it) } },
                ghostDraw={ frame,renderer ->
                    val ghost=arGhost
                    val activeSession=session.activeSession
                    if(ghost==null || activeSession==null || recreate || testActors) {
                        ghostAnchors.clear(); renderer.clear()
                    } else {
                        val anchors=ghostAnchors.update(activeSession,ghost.worldBillboards,session.frameMemorySessionId)
                        ghost.drawWorld(frame,renderer,anchors)
                    }
                },
                floorScene = {
                    val route = guidance?.takeIf { epoch == session.frameMemorySessionId }
                    val marks=scoutMarks.filter { it.epoch==session.frameMemorySessionId && active===live && !recreate && !testActors }
                    actors.floorAnchors?.takeUnless { recreate }?.let { anchors ->
                        val shot = coordinator.currentShot()
                        val target = coordinator.lockedSpotForShot(shot.shotNumber)?.takeIf { validLock(masterEpoch,session.frameMemorySessionId,true) }
                        val shapes=if(showPlacement && !recording && !actors.positions.refining && !testActors) {
                            val product=com.framelock.app.vision.guideFor(shot.shotTypeId).shape==com.framelock.app.vision.Shape.PRODUCT
                            listOf(if(product) PlacementShape.PRODUCT else if(ShootingSession.standingA) PlacementShape.STANDING else PlacementShape.SEATED,
                                if(ShootingSession.standingB) PlacementShape.STANDING else PlacementShape.SEATED)
                        } else emptyList()
                        FloorScene(anchors, target, if (target != null && !shot.intentionalLineCross) shot.legalSide else null,route,marks,shapes)
                    } ?: if(route!=null || marks.isNotEmpty()) FloorScene(null,null,null,route,marks) else null
                }
            ))
            preview = surface
            content.addView(surface, 0)
        } catch (e: Exception) {
            showError(e)
        } catch (e: LinkageError) {
            showError(e)
        }
    }

    private fun showError(error: Throwable) {
        if (isFinishing || isDestroyed) return
        Log.e("ArActivity", "AR camera failed", error)
        com.framelock.app.capture.CameraDiagnostics.record("AR guide session failure: ${error.javaClass.simpleName}")
        cameraReady = false
        if (active === live) switchSource(null)
        if (testActors || active is ReplayPoseSource) return
        if (!running) {
            runCatching { actors.reset() }
            runCatching { session.close() }
        }
        leaveAr("AR couldn’t start. You can rehearse without AR in Studio.")
    }

    private fun leaveAr(message: String) {
        if (testActors || active is ReplayPoseSource || isFinishing) return
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        finish()
    }

    override fun onPause() {
        saveClip=false
        if(filming) { filming=false;clip.stop() }
        faceDepth=null
        if(arGhostOn) closeArGhost()
        foreground = false
        clearRoute()
        resetScout()
        voiceReady = false
        speech?.stop()
        speech?.shutdown()
        speech = null
        VisualAnalysisRuntime.pipeline.stop()
        VisualAnalysisRuntime.faceProbe=null
        faceProbe?.let { probe ->
            probe.enabled=false
            Thread({ probe.close() },"FrameLock face model close").start()
        }
        faceProbe=null
        if (recreate) exitRecreate()
        content.removeCallbacks(waitForCapture)
        if (recording) logTake("onPause retaining take")
        content.removeCallbacks(tick)
        cameraReady = false
        gyro.setActive(false)
        switchSource(null)
        replayLabel = "Replay"
        if (running) {
            running = false
            preview?.onPause()
            runCatching { session.pause() }.onFailure {
                com.framelock.app.capture.CameraDiagnostics.record("AR guide pause failed: ${it.javaClass.simpleName}")
            }
        }
        super.onPause()
    }

    override fun onDestroy() {
        memory.close()
        content.removeCallbacks(tick)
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
