package com.framelock.app.ghost

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.framelock.app.BuildConfig
import com.framelock.app.capture.DeviceCapabilityEngine
import com.framelock.app.vision.BodyLandmarker
import com.framelock.app.vision.BodyGeometry
import com.framelock.app.vision.Mark
import android.graphics.BitmapFactory
import java.io.File
import com.framelock.app.vision.MediaPipeEyelineAnalyzer
import com.framelock.app.vision.NativeVision
import com.framelock.app.vision.Shape
import com.framelock.app.vision.guideFor
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Main thread owns the overlay and locked bitmaps. The single worker owns all native models.
 * No frame or cutout is persisted. A generation check prevents stale results after clearing.
 */
internal class PersonGhostController(private val activity:ComponentActivity,shotId:String,
    side:com.framelock.core.model.LegalSide?=null,private val spatial:Boolean=false) {
    private val slots=mirroredSlots(slotsFor(shotId),side)
    private val wholeBody=guideFor(shotId).shape==Shape.BODY
    val available=slots.isNotEmpty()
    val supported=available && NativeVision.supported
    val slotRoles get()=slots.map { it.role }
    val bodyGuideAvailable get()=wholeBody && !spatial
    var bodyPoseStatus by mutableStateOf<String?>(null)
        private set
    var bodyTargetName by mutableStateOf<String?>(null)
        private set
    var bodyLocked by mutableStateOf(false)
        private set
    var bodyReferenceNotice by mutableStateOf<String?>(null)
        private set
    private var pendingBodyReference:Pair<File,String>?=null
    private var referenceLoading=false
    var status by mutableStateOf("Tap a visible face to lock it.")
        private set
    var isClosed=false
        private set
    private var active=false
    private var generation=0
    private var pending:Pair<Float,Float>?=null
    private var replacement:Int?=null
    private var refreshing=false
    private var scan by mutableStateOf<ScanState?>(null)
    val scanActive get()=scan!=null
    val scanProgress get()=scan?.let { "Scan ${slots[it.slot].role} · "+scanBins.joinToString(" ") { bin -> if(bin in it.filled) "✓$bin°" else "$bin°" } }.orEmpty()
    private var scanPending:Int?=null
    private var scanPausedAt:Long?=null
    fun skipScan() { scan=null; scanPending=null; view.scanFilled=null; view.invalidate(); generation++; status="Using the captured views." }
    fun rescan(role:String) {
        cancelBodyReference()
        val p=people.firstOrNull { slots[it.index].role==role } ?: return
        generation++; scanPending=null
        val initial=p.views.take(1)
        publish(people.map { if(it.index==p.index) it.copy(views=initial) else it },emptyList())
        val filled=initial.mapNotNull { v -> scanBins.firstOrNull { kotlin.math.abs(v.yaw-it)<=8 } }.toSet()
        scan=ScanState(p.index,SystemClock.elapsedRealtime(),filled)
        view.scanFilled=filled; view.invalidate()
        status="Turn your head slowly left, then right."
    }
    private var people=emptyList<LockedPerson>()
    private val bitmapLock=Any()
    private var next=0L
    private var lastPublished=0L
    @Volatile private var thermalPaused=false
    private val busy=AtomicBoolean()
    private val worker=Executors.newSingleThreadExecutor()
    private val analyzer=MediaPipeEyelineAnalyzer(activity.applicationContext)
    private var detector:FaceLandmarker?=null
    private var segmenter:PersonCutout?=null
    private var body:BodyLandmarker?=null
    private var lastBodyTime=0L
    private var lastBody:BodySignature?=null
    private var lastBodyGeometry:BodyGeometry?=null
    private var lastBodyGeneration=-1
    private var videoTime=0L
    val view=PersonGhostView(activity,slots,::tap).apply { this.spatial=this@PersonGhostController.spatial }
    @Volatile var worldBillboards:Map<Int,WorldBillboard> = emptyMap()
        private set
    private var rotationBase:com.framelock.app.ar.gl.Quaternion?=null
    private var currentRotation:com.framelock.app.ar.gl.Quaternion?=null
    private var intrinsics:GhostIntrinsics?=null
    private var rotationVersion=-1L
    fun updateRotation(rotation:com.framelock.app.ar.gl.Quaternion?,calibration:GhostIntrinsics?,version:Long) {
        if(rotationVersion!=version) { rotationBase=null; rotationVersion=version }
        currentRotation=rotation; intrinsics=calibration
        view.homography=if(rotation!=null && rotationBase!=null && calibration!=null)
            rotationHomography(calibration,rotationBase!!,rotation) else null
        view.invalidate()
    }
    fun drawWorld(frame:com.google.ar.core.Frame,renderer:GhostBillboardRenderer,anchors:Map<Int,WorldBillboard>) =
        synchronized(bitmapLock) { if(thermalPaused) renderer.clear() else renderer.draw(frame,people,anchors,slots) }

    private val watchdog=object:Runnable {
        override fun run() {
            if(!active || isClosed) return
            if(lastPublished>0 && SystemClock.elapsedRealtime()-lastPublished>1500) {
                people=people.map { it.copy(lastFace=null,matched=false,matchSinceMs=null,poseEvaluation=null) }
                view.render(people,emptyList()); updateBodyStatus()
                status="Live alignment unavailable. Tap Replace to lock again."
            }
            view.postDelayed(this,500)
        }
    }

    fun setActive(enabled:Boolean):Boolean {
        if(isClosed) return false
        active=enabled && supported
        generation++
        pending=null
        scan=null; scanPending=null; view.scanFilled=null
        replacement=null
        refreshing=false
        rotationBase=null
        view.homography=null
        next=0
        lastPublished=0
        thermalPaused=false
        view.meshEnabled=true
        view.removeCallbacks(watchdog)
        view.visibility=if(active) View.VISIBLE else View.GONE
        view.acceptTouches=active
        if(active) {
            status="Tap a visible face to lock it."
            view.postDelayed(watchdog,500)
        } else {
            clear()
            status=if(enabled && !supported) NativeVision.unavailableReason else "Ghost off"
        }
        return active
    }

    fun replace(role:String) {
        if(!active) return
        cancelBodyReference()
        val index=slots.indexOfFirst { it.role==role }
        if(index<0) return
        generation++
        scan=null; scanPending=null; view.scanFilled=null
        replacement=index
        refreshing=false
        pending=null
        publish(people.map { if(it.index==index) it.copy(matched=false,matchSinceMs=null,poseEvaluation=null) else it },emptyList())
        status="Tap the new face for subject $role."
    }

    fun refresh(role:String) {
        if(!active) return
        cancelBodyReference()
        val index=slots.indexOfFirst { it.role==role }
        val person=people.firstOrNull { it.index==index }
        val face=person?.lastFace
        if(face==null || SystemClock.elapsedRealtime()-person.lastSeenMs>500) {
            status="Wait for a visible tracked subject before refreshing."; return
        }
        generation++
        scan=null; scanPending=null; view.scanFilled=null
        replacement=index; refreshing=true; pending=face.cx to face.cy
        status="Hold the subject still while refreshing."
    }

    fun clear() {
        generation++
        cancelBodyReference()
        pending=null
        scan=null; scanPending=null; view.scanFilled=null
        view.acceptTouches=active && !thermalPaused
        replacement=null
        refreshing=false
        rotationBase=null
        view.homography=null
        publish(emptyList(),emptyList())
        status="Tap a visible face to lock it."
        lastPublished=0
    }

    private fun tap(x:Float,y:Float) {
        if(!active || x !in 0f..1f || y !in 0f..1f) return
        if(replacement==null && people.size>=slots.size) {
            status="All slots are locked. Choose Replace A or B to change a person."
            return
        }
        pending=x to y
        status="Capturing the selected person…"
    }

    private fun cancelBodyReference() {
        pendingBodyReference=null
        referenceLoading=false
        bodyReferenceNotice=null
    }

    fun pauseForCapture() {
        generation++
        cancelBodyReference()
        scan=null; scanPending=null; view.scanFilled=null
        pending=null
        view.acceptTouches=false
        people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null,poseEvaluation=null) }
        view.render(people,emptyList()); updateBodyStatus()
        lastPublished=0
        if(active) status="Guide paused during capture."
    }

    /** The supplier is invoked only after the intake throttle and worker ownership checks. */
    fun canCopyWorldFrame()=!busy.get()
    fun offer(worldFrame:GhostWorldFrame?=null,deferred:Boolean=false,bitmap:(Int)->Bitmap?) {
        if(!active || isClosed) return
        val now=SystemClock.elapsedRealtime()
        val interval=ghostIntervalMs(DeviceCapabilityEngine.thermal(activity.applicationContext))
        if(interval==null) {
            if(!thermalPaused) {
                thermalPaused=true
                if(referenceLoading) {
                    cancelBodyReference()
                    bodyReferenceNotice="Reference analysis paused. Choose the reference again when the phone cools."
                }
                view.meshEnabled=false
                generation++
                pending=null
                scanPending=null
                scanPausedAt=now
                scan=scan?.copy(candidate=null,count=0)
                people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null,poseEvaluation=null) }
                view.render(people,emptyList()); updateBodyStatus()
                lastPublished=0
            }
            view.acceptTouches=false
            status="Ghost paused while the phone cools down."
            return
        }
        scanPausedAt?.let { paused -> scan=scan?.let { it.copy(started=it.started+now-paused) } }
        scanPausedAt=null
        thermalPaused=false
        view.meshEnabled=true
        view.acceptTouches=true
        if(now<next || !busy.compareAndSet(false,true)) return
        val temperature=DeviceCapabilityEngine.thermal(activity.applicationContext)
        if(bodyGuideAvailable && pendingBodyReference!=null) {
            if(!bodySampleDue(now,lastBodyTime,temperature)) {
                if(temperature>=2) bodyPoseStatus="Body pose not verified · waiting for the phone to cool."
                busy.set(false); return
            }
            val reference=pendingBodyReference!!
            pendingBodyReference=null
            loadBodyReference(reference.first,reference.second)
            return
        }
        if(bodyGuideAvailable && (pending!=null || scanPending!=null) && !bodySampleDue(now,lastBodyTime,temperature)) {
            if(temperature>=2) status="Body capture paused while the phone cools down."
            busy.set(false); return
        }
        val request=pending
        val scanRequest=scanPending
        val scanSnapshot=scan
        val refresh=refreshing
        val desiredIndex=replacement ?: slots.indices.firstOrNull { i -> people.none { it.index==i } }
        val snapshot=people
        val token=generation
        val capturedRotation=currentRotation
        val capturedIntrinsics=intrinsics
        val warped=view.homography?.copyOf()
        val viewHeight=view.height.toFloat()
        val rotationEvidenceMissing=rotationBase!=null && (capturedRotation==null || capturedIntrinsics==null)
        val dimension=if(request!=null || scanRequest!=null) 960 else 480
        val immediate=if(deferred) null else try { bitmap(dimension) } catch(_:Exception) { null }
        if(!deferred && immediate==null) { busy.set(false); return }
        pending=null
        scanPending=null
        next=now+interval
        worker.execute {
            val frame=immediate ?: try { bitmap(dimension) } catch(_:Exception) { null }
            if(frame==null) { activity.runOnUiThread { busy.set(false) }; return@execute }
            var created:Bitmap?=null
            try {
                val analysisStarted=System.nanoTime()
                val faces=NativeVision.create { detect(frame,now,dimension==960 && !spatial) }
                if(BuildConfig.DEBUG) Log.d("FrameLock","PersonGhost detect ${(System.nanoTime()-analysisStarted)/1e6} ms")
                val aspect=frame.width.toFloat()/frame.height
                val bodyThermal=DeviceCapabilityEngine.thermal(activity.applicationContext)
                val bodyNeeded=wholeBody && (snapshot.isNotEmpty() || (bodyGuideAvailable && request!=null))
                var frameBody:BodyGeometry?=null
                if(bodyNeeded && bodySampleDue(now,lastBodyTime,bodyThermal)) {
                    lastBodyTime=SystemClock.elapsedRealtime()
                    lastBodyGeneration=token
                    frameBody=runCatching { bodyObservation(frame) }.getOrNull()
                    lastBodyGeometry=frameBody
                    lastBody=bodySignature(frameBody,aspect)
                }
                val currentGeometry=lastBodyGeometry.takeIf { lastBodyGeneration==token && now-lastBodyTime<=1000 && bodyThermal<2 }
                val currentBody=lastBody.takeIf { now-lastBodyTime<=1000 && bodyThermal<2 }
                var updated=track(snapshot,if(faces.size>2 || rotationEvidenceMissing) emptyList() else faces,aspect,now,warped,viewHeight,currentBody,currentGeometry)
                var nextScan=scanSnapshot
                var nextScanRequest:Int?=null
                var message=when {
                    faces.size>slots.size && faces.size>2 -> "Multiple people detected. Frame only the intended subjects."
                    rotationEvidenceMissing -> "Waiting for fresh rotation evidence."
                    wholeBody && snapshot.isNotEmpty() && currentBody==null -> "Keep the full body visible."
                    updated.isEmpty() -> "Tap a visible face to lock it."
                    updated.any { it.lastFace==null } -> "Subject lost. Use Replace to lock again."
                    updated.all { it.matched } -> "Aligned. Hold steady."
                    else -> updated.firstOrNull { !it.matched }?.let {
                        if(slots[it.index].rearView) "Rear view guide · alignment unverified."
                        else it.lastFace?.let { face ->
                            val observed=faces.minByOrNull { b -> kotlin.math.hypot(b.face.cx-face.cx,b.face.cy-face.cy) }
                            val transform=observed?.let { b -> similarity(b.landmarks.map { p -> GhostPoint(p.x*frame.width/frame.height,p.y) },warpLandmarks(it.landmarks,warped,viewHeight)) }
                            geometryInstruction(transform,face,slots[it.index],frame.width.toFloat()/frame.height)
                        }
                    } ?: "Adjust framing."
                }
                if(scanSnapshot!=null && request==null) {
                    val person=updated.firstOrNull { it.index==scanSnapshot.slot }
                    val index=snapshot.indexOfFirst { it.index==scanSnapshot.slot }
                    val assignment=trackAssignment(snapshot.map { it.track?.takeIf { _ -> it.lastFace!=null } },faces,now,frame.width.toFloat()/frame.height)
                    val observed=assignment.getOrNull(index)?.let { faces[it] }
                    if(scanSnapshot.finished(now)) {
                        nextScan=null; message="Scan finished · using captured angles."
                    } else if(observed!=null && faces.size<=2) {
                        val rejection=quality(frame,observed,70f)
                        val state=scanSnapshot.observe(observed.yaw,rejection==null,now)
                        nextScan=state
                        if(scanRequest!=null && state.candidate==scanRequest && rejection==null && person!=null) {
                            val cut=crop(frame,observed,faces.filter { it!==observed },null,0f,frameBody)
                            if(cut!=null) {
                                val capture=makeCapture(cut,observed,true)
                                created=capture.image
                                updated=updated.map { if(it.index==person.index) it.copy(views=it.views+capture) else it }
                                nextScan=state.capture(scanRequest)
                            }
                        } else if(state.count>=2) nextScanRequest=state.candidate
                        message=rejection ?: if(nextScan?.complete==true) "Scan ready · turn further or skip optional angles." else "Turn your head slowly left, then right."
                    } else {
                        nextScan=scanSnapshot.copy(candidate=null,count=0)
                        message="Keep the locked subject visible."
                    }
                }
                if(request!=null && desiredIndex!=null) {
                    val selected=tapFace(faces,request.first,request.second)
                    if(selected==null || faces.size>2) message="Tap one clearly visible face."
                    else {
                        val face=faces[selected]
                        val otherAssigned=updated.firstOrNull { it.index!=desiredIndex && it.lastFace!=null &&
                            kotlin.math.hypot(it.lastFace.cx-face.face.cx,it.lastFace.cy-face.face.cy)<.05f }
                        val old=snapshot.firstOrNull { it.index==desiredIndex }
                        val motion=old?.capturedFace?.let { kotlin.math.hypot(it.cx-face.face.cx,it.cy-face.face.cy) } ?: 1f
                        val refreshValid=!refresh || (old?.track!=null && motion<=.05f &&
                            clothingDifference(old.track.clothing,face.clothing)<.2f)
                        val quality=if(!refreshValid) "Return to the captured position before refreshing" else quality(frame,face)
                        val crop=if(otherAssigned!=null || quality!=null) null else NativeVision.create {
                            crop(frame,face,faces.filterIndexed { i,_ -> i!=selected },if(refresh) old?.mask else null,motion,frameBody)
                        }
                        if(crop==null) message=quality ?: if(wholeBody) "Show the entire person and tap again." else "Separate people and keep the face in frame."
                        else {
                            val (image,anchorX,anchorY,faceHeight)=crop
                            created=image
                            val billboard=worldFrame?.let { worldBillboard(it,slots[desiredIndex],image.width,image.height,anchorX,anchorY,faceHeight) }
                            val capture=makeCapture(crop,face,false)
                            val locked=LockedPerson(desiredIndex,image,anchorX,anchorY,faceHeight,face.face,now,
                                track=updateTrack(null,face.face,now,face.clothing),landmarks=targetLandmarks(face.landmarks,face.face,slots[desiredIndex],frame.width.toFloat()/frame.height),
                                world=if(refresh) old?.world ?: billboard else billboard,mask=crop.mask,capturedFace=face.face,body=crop.body,
                                defaultPose=crop.defaultPose,poseTarget=if(refresh && old?.poseTarget!=old?.defaultPose) old?.poseTarget ?: crop.defaultPose else crop.defaultPose,
                                bodyHeightInFaces=crop.bodyHeightInFaces,
                                views=listOf(capture)+if(refresh) old?.views?.drop(1).orEmpty() else emptyList())
                            updated=(updated.filter { it.index!=desiredIndex }+locked).sortedBy { it.index }
                            message="Subject ${slots[desiredIndex].role} locked. " +
                                if(updated.size<slots.size) "Tap the next face." else "Move to match the ghost."
                            val distance=capturedIntrinsics?.let { estimatedDistance(it.fy,slots[desiredIndex].faceHeight*viewHeight.toDouble()) }
                            if(distance!=null) message+=" · About ${String.format(java.util.Locale.US,"%.1f",distance)} m away." +
                                if(distance<.8) " Step back and zoom if available." else ""
                            worldFrame?.let { worldDistanceHint(it,slots[desiredIndex]) }?.let { message+=" · $it" }
                            if(!refresh && !spatial) {
                                nextScan=ScanState(desiredIndex,now,scanBins.filter { kotlin.math.abs(capture.yaw-it)<=8 }.toSet())
                                nextScanRequest=null
                                message+=" Turn your head slowly left, then right."
                            }
                        }
                    }
                }
                val result=updated
                val luminance=slots.mapIndexed { index,slot ->
                    val samples=(-2..2).flatMap { y -> (-2..2).map { x ->
                        val px=((slot.cx+x*slot.faceHeight*.12f)*frame.width).toInt().coerceIn(0,frame.width-1)
                        val py=((slot.cy+y*slot.faceHeight*.12f)*frame.height).toInt().coerceIn(0,frame.height-1)
                        val p=frame.getPixel(px,py)
                        (.299*android.graphics.Color.red(p)+.587*android.graphics.Color.green(p)+.114*android.graphics.Color.blue(p))/255
                    } }
                    index to samples.average().toFloat()
                }.toMap()
                val createdImage=created
                activity.runOnUiThread {
                    try { if(token!=generation || !active || isClosed) createdImage?.recycle()
                    else {
                        val fresh=SystemClock.elapsedRealtime()-now<=1500
                        val displayed=if(fresh) result else result.map { it.copy(matched=false,matchSinceMs=null,poseEvaluation=null) }
                        val matched=displayed.any { value -> value.matched && people.none { it.index==value.index && it.matched } }
                        publish(displayed,if(fresh) faces else emptyList())
                        scan=nextScan?.let { state ->
                            val retained=people.firstOrNull { it.index==state.slot }?.views.orEmpty()
                            state.copy(filled=scanBins.filter { bin -> retained.any { v -> kotlin.math.abs(v.yaw-bin)<=8 } }.toSet())
                        }
                        scanPending=nextScanRequest
                        view.scanFilled=scan?.filled
                        view.backgroundLuma=luminance
                        if(createdImage!=null) { replacement=null; refreshing=false }
                        if(createdImage!=null && rotationBase==null && capturedIntrinsics!=null) rotationBase=capturedRotation
                        status=if(fresh) message else "Waiting for fresh alignment evidence."
                        lastPublished=SystemClock.elapsedRealtime()
                        if(matched && activity.getSharedPreferences("creative",0).getBoolean("haptics",true))
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    } } finally { busy.set(false) }
                }
            } catch(error:Exception) {
                created?.recycle()
                activity.runOnUiThread {
                    try { if(token==generation && active && !isClosed) {
                        people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null,poseEvaluation=null) }
                        view.render(people,emptyList()); updateBodyStatus()
                        status="Person guidance unavailable: ${error.message ?: error.javaClass.simpleName}"
                    } } finally { busy.set(false) }
                }
            } finally { frame.recycle() }
        }
    }

    private fun detect(bitmap:Bitmap,now:Long,retainMesh:Boolean):List<FaceBox> {
        val model=detector ?: NativeVision.create {
            FaceLandmarker.createFromOptions(activity.applicationContext,FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").setDelegate(Delegate.CPU).build())
                .setRunningMode(RunningMode.VIDEO).setNumFaces(3).setOutputFacialTransformationMatrixes(true)
                .setOutputFaceBlendshapes(true).build())
        }.also { detector=it }
        videoTime=maxOf(videoTime+1,now)
        return BitmapImageBuilder(bitmap).build().use { image ->
            val result=model.detectForVideo(image,videoTime)
            val matrices=result.facialTransformationMatrixes().orElse(emptyList())
            val blends=result.faceBlendshapes().orElse(emptyList())
            result.faceLandmarks().mapIndexedNotNull { index,points ->
                if(points.isEmpty()) return@mapIndexedNotNull null
                val pose=matrices.getOrNull(index)?.let(::headPose)
                val labels=blends.getOrNull(index)?.associate { it.categoryName() to it.score() }.orEmpty()
                val blink=labels["eyeBlinkLeft"]?.let { a -> labels["eyeBlinkRight"]?.let { b -> maxOf(a,b) } }
                val box=FaceBox(points.minOf { it.x() },points.minOf { it.y() },points.maxOf { it.x() },points.maxOf { it.y() },
                    matrices.getOrNull(index)?.let(analyzer::extractHeadYawDegrees)?.toFloat(),pose,
                    listOf(33,263,1,61,291).mapNotNull { points.getOrNull(it)?.let { point -> GhostPoint(point.x(),point.y()) } },
                    blink=blink,jaw=labels["jawOpen"],meshLandmarks=if(retainMesh) points.map { MeshPoint(it.x(),it.y(),it.z()) } else emptyList(), faceMatrix=if(retainMesh) matrices.getOrNull(index)?.copyOf() else null)
                box.takeIf { it.width>0 && it.height>.025f && it.left>=0 && it.right<=1 && it.top>=0 && it.bottom<=1 }
                    ?.let { it.copy(clothing=clothing(bitmap,it)) }
            }
        }
    }

    private fun track(previous:List<LockedPerson>,faces:List<FaceBox>,aspect:Float,now:Long,warped:FloatArray?,viewHeight:Float,
                      currentBody:BodySignature?,currentGeometry:BodyGeometry?):List<LockedPerson> {
        val assignments=trackAssignment(previous.map { it.track?.takeIf { _ -> it.lastFace!=null } },faces,now,aspect)
        return previous.mapIndexed { i,person ->
            val box=assignments[i]?.let { faces[it] }
            val live=box?.face
            if(live==null) person.copy(lastFace=person.lastFace?.takeIf { now-person.lastSeenMs<=1500 },matched=false,matchSinceMs=null,errors=emptyList(),poseEvaluation=null)
            else {
                val state=updateTrack(person.track,live,now,box.clothing)
                val reference=warpLandmarks(person.landmarks,warped,viewHeight)
                val error=alignmentError(box,slots[person.index],reference,aspect)
                val errors=if(error==null) emptyList() else (person.errors+error).takeLast(5)
                val pose=if(bodyGuideAvailable) evaluateBodyPose(warpBodyTarget(person.poseTarget,slots[person.index],person.bodyHeightInFaces,aspect,viewHeight,warped),
                    currentGeometry.takeIf { faces.size==1 && bodyBelongsToFace(it,live) },aspect) else null
                val bodyGood=if(bodyGuideAvailable) pose?.matches==true else !wholeBody || bodyMatches(person.body,currentBody)==true
                val good=!spatial && bodyGood &&
                    medianError(errors)?.let { isMatch(it,person.matched) }==true
                val since=if(good) person.matchSinceMs ?: now else null
                person.copy(lastFace=state.face,lastSeenMs=now,matchSinceMs=since,matched=since!=null && now-since>=400,
                    track=state,errors=errors,poseEvaluation=pose)
            }
        }
    }

    private fun clothing(bitmap:Bitmap,face:FaceBox):List<Float> {
        val bins=FloatArray(12); val hsv=FloatArray(3)
        val left=(face.left*bitmap.width).toInt().coerceIn(0,bitmap.width-1)
        val right=(face.right*bitmap.width).toInt().coerceIn(left+1,bitmap.width)
        val top=((face.bottom+face.height*.35f)*bitmap.height).toInt().coerceIn(0,bitmap.height)
        val bottom=((face.bottom+face.height*1.2f)*bitmap.height).toInt().coerceIn(top,bitmap.height)
        var count=0
        for(y in top until bottom step 4) for(x in left until right step 4) {
            android.graphics.Color.colorToHSV(bitmap.getPixel(x,y),hsv)
            val bin=if(hsv[1]<.15f) if(hsv[2]<.35f) 10 else 11 else (hsv[0]/36).toInt().coerceIn(0,9)
            bins[bin]++; count++
        }
        return if(count<10) emptyList() else bins.map { it/count }
    }

    private fun quality(bitmap:Bitmap,face:FaceBox,maxYaw:Float=25f):String? {
        val x0=(face.left*bitmap.width).toInt().coerceIn(1,bitmap.width-2)
        val y0=(face.top*bitmap.height).toInt().coerceIn(1,bitmap.height-2)
        val x1=(face.right*bitmap.width).toInt().coerceIn(x0+1,bitmap.width-1)
        val y1=(face.bottom*bitmap.height).toInt().coerceIn(y0+1,bitmap.height-1)
        fun gray(x:Int,y:Int):Double { val p=bitmap.getPixel(x,y); return .299*android.graphics.Color.red(p)+.587*android.graphics.Color.green(p)+.114*android.graphics.Color.blue(p) }
        var count=0; var clipped=0; var sum=0.0; var square=0.0
        for(y in y0 until y1 step 2) for(x in x0 until x1 step 2) {
            val g=gray(x,y); val lap=4*g-gray(x-1,y)-gray(x+1,y)-gray(x,y-1)-gray(x,y+1)
            if(g<15 || g>240) clipped++
            sum+=lap; square+=lap*lap; count++
        }
        return lockQuality(face,square/count-(sum/count)*(sum/count),clipped.toFloat()/count,maxYaw)
    }

    private data class Cut(val image:Bitmap,val anchorX:Float,val anchorY:Float,val heightPx:Float,val mask:FloatArray,val body:BodySignature?,val landmarks:List<GhostPoint>,val meshLandmarks:List<MeshPoint>,val defaultPose:BodyPoseTarget?,val bodyHeightInFaces:Float)

    private fun makeCapture(cut:Cut,face:FaceBox,smaller:Boolean):ViewCapture {
        val scale=if(smaller) minOf(1f,720f/maxOf(cut.image.width,cut.image.height)) else 1f
        val bitmap=if(scale<1) Bitmap.createScaledBitmap(cut.image,(cut.image.width*scale).roundToInt().coerceAtLeast(1),
            (cut.image.height*scale).roundToInt().coerceAtLeast(1),true).also { if(it!==cut.image) cut.image.recycle() } else cut.image
        return ViewCapture(face.yaw ?: 0f,face.pose?.pitch ?: 0f,bitmap,cut.anchorX,cut.anchorY,cut.heightPx*scale,cut.landmarks,cut.mask,meshLandmarks=cut.meshLandmarks,faceMatrix=face.faceMatrix)
    }

    private fun bodyObservation(frame:Bitmap):com.framelock.app.vision.BodyGeometry? {
        val model=body ?: BodyLandmarker(activity.applicationContext).also { body=it }
        return model.observe(frame,0,floatArrayOf(0f,0f,1f,0f,0f,1f))
    }

    private fun crop(frame:Bitmap,face:FaceBox,others:List<FaceBox>,previous:FloatArray?,motion:Float,frameBody:BodyGeometry?):Cut? {
        val observation=if(bodyGuideAvailable) frameBody?.takeIf { bodyBelongsToFace(it,face.face) }
            else if(wholeBody) bodyObservation(frame) else null
        val bodyBounds=if(wholeBody) {
            observation?.fullBounds?.let {
                CropBox((it.left-.05f).coerceAtLeast(0f),(it.top-.07f).coerceAtLeast(0f),
                    (it.right+.05f).coerceAtMost(1f),(it.bottom+.04f).coerceAtMost(1f))
            }
        } else null
        val box=faceCrop(face,frame.width.toFloat()/frame.height,wholeBody,bodyBounds) ?: return null
        if(others.any { box.contains(it.face.cx,it.face.cy) }) return null
        val left=(box.left*frame.width).roundToInt().coerceIn(0,frame.width-1)
        val top=(box.top*frame.height).roundToInt().coerceIn(0,frame.height-1)
        val right=(box.right*frame.width).roundToInt().coerceIn(left+1,frame.width)
        val bottom=(box.bottom*frame.height).roundToInt().coerceIn(top+1,frame.height)
        val bitmap=Bitmap.createBitmap(frame,left,top,right-left,bottom-top)
        try {
            val start=System.nanoTime()
            val model=segmenter ?: PersonCutout(activity.applicationContext).also { segmenter=it }
            val cut=model.cutWithMask(bitmap,previous,motion) ?: return null
            if(BuildConfig.DEBUG) Log.d("FrameLock","PersonGhost segment ${(System.nanoTime()-start)/1e6} ms")
            return Cut(cut.bitmap,(face.face.cx*frame.width-left)/bitmap.width,
                (face.face.cy*frame.height-top)/bitmap.height,face.height*frame.height,cut.alpha,
                bodySignature(observation,frame.width.toFloat()/frame.height),
                face.landmarks.map { GhostPoint((it.x*frame.width-left)/bitmap.width,(it.y*frame.height-top)/bitmap.height) },
                face.meshLandmarks.map { MeshPoint((it.x*frame.width-left)/bitmap.width,(it.y*frame.height-top)/bitmap.height,it.z*frame.width/bitmap.width) },
                if(bodyGuideAvailable) bodyTarget(observation,frame.width.toFloat()/frame.height,Mark(face.face.cx,face.face.cy),true,"Relaxed arms") else null,
                if(bodyGuideAvailable) (observation?.fullBounds?.height ?: 0f)/face.height else 0f)
        } finally { if(bitmap!==frame) bitmap.recycle() }
    }

    private fun publish(next:List<LockedPerson>,faces:List<FaceBox>) = synchronized(bitmapLock) {
        val old=people
        val kept=evictViews(next.flatMap { p -> p.views.mapIndexed { i,v -> ViewBudgetItem(p.index,i,v.yaw,v.image.allocationByteCount.toLong()) } })
        people=next.map { p -> p.copy(views=p.views.filterIndexed { i,_ -> kept.any { it.slot==p.index && it.index==i } }) }
        worldBillboards=people.mapNotNull { person -> person.world?.let { person.index to it } }.toMap()
        view.render(people,faces); updateBodyStatus()
        val retained=people.flatMap { listOf(it.image)+it.views.map(ViewCapture::image) }.toSet()
        discardedViews(old.flatMap { listOf(it.image)+it.views.map(ViewCapture::image) },
            next.flatMap { listOf(it.image)+it.views.map(ViewCapture::image) },retained).forEach { it.recycle() }
    }

    private fun updateBodyStatus() {
        if(!bodyGuideAvailable) return
        val person=people.singleOrNull()
        bodyLocked=person!=null
        bodyTargetName=person?.poseTarget?.label
        bodyPoseStatus=person?.let {
            val result=it.poseEvaluation
            if(referenceLoading) "Body pose not verified · reading reference."
            else if(result?.meanErrorDeg==null || result.maxErrorDeg==null) "Body pose not verified · show the whole body and limbs."
            else "${result.instruction} · mean ${result.meanErrorDeg.roundToInt()}° / max ${result.maxErrorDeg.roundToInt()}°"
        }
    }

    fun useRelaxedPose() {
        if(!active || !bodyGuideAvailable || scanActive || replacement!=null || pending!=null) return
        val person=people.singleOrNull() ?: return
        generation++
        cancelBodyReference()
        publish(listOf(person.copy(poseTarget=person.defaultPose,poseEvaluation=null,matched=false,matchSinceMs=null,errors=emptyList())),emptyList())
        if(person.defaultPose==null) bodyReferenceNotice="Relaxed pose not verified. Refresh with all joints visible or choose a reference."
    }

    fun chooseBodyReference(file:File,name:String) {
        if(!active || !bodyGuideAvailable || scanActive || people.size!=1 || replacement!=null || pending!=null) return
        generation++
        pendingBodyReference=file to name
        referenceLoading=true
        bodyReferenceNotice="Reading reference pose…"
        val person=people.single()
        publish(listOf(person.copy(matched=false,matchSinceMs=null,poseEvaluation=null,errors=emptyList())),emptyList())
    }

    /** Run exactly once for the selected saved photo, on the existing inference worker. */
    private fun loadBodyReference(file:File,name:String) {
        val token=generation
        val person=people.singleOrNull()
        worker.execute {
            var target:BodyPoseTarget?=null
            var message="Reference pose not verified. Choose one clearly visible full body."
            try {
                if(person!=null && DeviceCapabilityEngine.thermal(activity.applicationContext)<2) {
                    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeFile(file.path,bounds)
                    require(bounds.outWidth>0 && bounds.outHeight>0)
                    var sample=1
                    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>960) sample*=2
                    val bitmap=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply { inSampleSize=sample })
                    if(bitmap!=null) try {
                        lastBodyTime=SystemClock.elapsedRealtime()
                        lastBodyGeneration=-1
                        lastBodyGeometry=null
                        lastBody=null
                        target=bodyTarget(bodyObservation(bitmap),bitmap.width.toFloat()/bitmap.height,label=name.take(48))
                        if(target!=null) message="Reference pose loaded"
                    } finally { bitmap.recycle() }
                } else message="Reference analysis paused while the phone cools. Select it again when ready."
            } catch(error:Exception) {
                message="Reference pose unavailable: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                activity.runOnUiThread {
                    try {
                        if(token==generation && active && !isClosed) {
                            referenceLoading=false
                            val current=people.singleOrNull()
                            if(target!=null && current!=null) {
                                publish(listOf(current.copy(poseTarget=target,poseEvaluation=null,matched=false,matchSinceMs=null,errors=emptyList())),emptyList())
                            }
                            bodyReferenceNotice=message
                        }
                    } finally { busy.set(false) }
                }
            }
        }
    }
    /** Debug-only in-memory yaw sweep, serialized with live inference. */
    fun verifyFaceMesh() {
        if(!BuildConfig.DEBUG || spatial || !active || isClosed) return
        if(people.none { it.views.any { v -> v.meshLandmarks.size>=468 } }) {
            status="Lock a face before checking the mesh."
            return
        }
        if(thermalPaused || !busy.compareAndSet(false,true)) {
            status="Mesh check unavailable while analysis is busy or cooling."
            return
        }
        val token=generation
        val snapshot=people
        worker.execute {
            val rows=mutableListOf<String>()
            try {
                NativeVision.create {
                    FaceLandmarker.createFromOptions(activity.applicationContext,FaceLandmarker.FaceLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").setDelegate(Delegate.CPU).build())
                        .setRunningMode(RunningMode.IMAGE).setNumFaces(1).setOutputFacialTransformationMatrixes(true).build())
                }.use { model ->
                    val renderer=FaceMeshOverlay(activity.applicationContext)
                    for(person in snapshot) for(yaw in 0..60 step 10) {
                        if(DeviceCapabilityEngine.thermal(activity.applicationContext)>=4) {
                            rows.add("Paused: thermal limit reached.")
                            break
                        }
                        val bitmap=Bitmap.createBitmap(480,480,Bitmap.Config.ARGB_8888)
                        try {
                            val rendered=synchronized(bitmapLock) {
                                val canvas=android.graphics.Canvas(bitmap)
                                canvas.drawColor(android.graphics.Color.GRAY)
                                renderer.drawSweepFrame(canvas,person.views,yaw.toFloat())
                            }
                            val detected=if(rendered) BitmapImageBuilder(bitmap).build().use { image ->
                                model.detect(image).facialTransformationMatrixes().orElse(emptyList()).firstOrNull()?.let(::headPose)?.yaw
                            } else null
                            val result=if(detected==null) "Not verified" else
                                String.format(java.util.Locale.US,"detected %.1f°, error %.1f°",detected,kotlin.math.abs(detected-yaw))
                            rows.add("${slots[person.index].role} · ${yaw}°: $result")
                        } finally { bitmap.recycle() }
                    }
                }
            } catch(error:Exception) { rows.add("Mesh check unavailable: ${error.message ?: error.javaClass.simpleName}") }
            finally {
                activity.runOnUiThread {
                    busy.set(false)
                    if(token==generation && active && !isClosed && !activity.isFinishing) {
                        Log.i("FrameLock","Pose Ghost yaw sweep\n"+rows.joinToString("\n"))
                        android.app.AlertDialog.Builder(activity).setTitle("Face mesh yaw verification")
                            .setMessage(rows.joinToString("\n")).setPositiveButton("Close",null).show()
                    }
                }
            }
        }
    }
    fun close() {
        if(isClosed) return
        cancelBodyReference()
        isClosed=true
        active=false
        generation++
        view.removeCallbacks(watchdog)
        view.visibility=View.GONE
        view.acceptTouches=false
        publish(emptyList(),emptyList())
        worker.execute {
            runCatching { detector?.close() }
            runCatching { segmenter?.close() }
            runCatching { body?.close() }
            detector=null; segmenter=null; body=null
        }
        worker.shutdown()
    }
}
