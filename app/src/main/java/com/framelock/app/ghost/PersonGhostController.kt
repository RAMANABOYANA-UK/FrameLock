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
internal class PersonGhostController(private val activity:ComponentActivity,shotId:String) {
    private val slots=slotsFor(shotId)
    private val wholeBody=guideFor(shotId).shape==Shape.BODY
    val available=slots.isNotEmpty()
    val supported=available && NativeVision.supported
    val slotRoles get()=slots.map { it.role }
    var status by mutableStateOf("Tap a visible face to lock it.")
        private set
    var isClosed=false
        private set
    private var active=false
    private var generation=0
    private var pending:Pair<Float,Float>?=null
    private var replacement:Int?=null
    private var people=emptyList<LockedPerson>()
    private var next=0L
    private var lastPublished=0L
    private var thermalPaused=false
    private val busy=AtomicBoolean()
    private val worker=Executors.newSingleThreadExecutor()
    private val analyzer=MediaPipeEyelineAnalyzer(activity.applicationContext)
    private var detector:FaceLandmarker?=null
    private var segmenter:PersonCutout?=null
    private var body:BodyLandmarker?=null
    private var videoTime=0L
    val view=PersonGhostView(activity,slots,::tap)

    private val watchdog=object:Runnable {
        override fun run() {
            if(!active || isClosed) return
            if(lastPublished>0 && SystemClock.elapsedRealtime()-lastPublished>1500) {
                people=people.map { it.copy(lastFace=null,matched=false,matchSinceMs=null) }
                view.render(people,emptyList())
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
        replacement=null
        next=0
        lastPublished=0
        thermalPaused=false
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
        val index=slots.indexOfFirst { it.role==role }
        if(index<0) return
        generation++
        replacement=index
        pending=null
        publish(people.map { if(it.index==index) it.copy(matched=false,matchSinceMs=null) else it },emptyList())
        status="Tap the new face for subject $role."
    }

    fun clear() {
        generation++
        pending=null
        view.acceptTouches=active && !thermalPaused
        replacement=null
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

    fun pauseForCapture() {
        generation++
        pending=null
        view.acceptTouches=false
        people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null) }
        view.render(people,emptyList())
        lastPublished=0
        if(active) status="Guide paused during capture."
    }

    /** The supplier is invoked only after the intake throttle and worker ownership checks. */
    fun offer(bitmap:(Int)->Bitmap?) {
        if(!active || isClosed) return
        val now=SystemClock.elapsedRealtime()
        val interval=ghostIntervalMs(DeviceCapabilityEngine.thermal(activity.applicationContext))
        if(interval==null) {
            if(!thermalPaused) {
                thermalPaused=true
                generation++
                pending=null
                people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null) }
                view.render(people,emptyList())
                lastPublished=0
            }
            view.acceptTouches=false
            status="Ghost paused while the phone cools down."
            return
        }
        thermalPaused=false
        view.acceptTouches=true
        if(now<next || !busy.compareAndSet(false,true)) return
        val request=pending
        val desiredIndex=replacement ?: slots.indices.firstOrNull { i -> people.none { it.index==i } }
        val snapshot=people
        val token=generation
        val frame=try { bitmap(if(request!=null) 960 else 480) } catch(_:Exception) { null }
        if(frame==null) { busy.set(false); return }
        pending=null
        next=now+interval
        worker.execute {
            var created:Bitmap?=null
            try {
                val analysisStarted=System.nanoTime()
                val faces=NativeVision.create { detect(frame,now) }
                if(BuildConfig.DEBUG) Log.d("FrameLock","PersonGhost detect ${(System.nanoTime()-analysisStarted)/1e6} ms")
                var updated=track(snapshot,if(faces.size>2) emptyList() else faces,frame.width.toFloat()/frame.height,now)
                var message=when {
                    faces.size>slots.size && faces.size>2 -> "Multiple people detected. Frame only the intended subjects."
                    updated.isEmpty() -> "Tap a visible face to lock it."
                    updated.any { it.lastFace==null } -> "Subject lost. Use Replace to lock again."
                    updated.all { it.matched } -> "Aligned. Hold steady."
                    else -> updated.firstOrNull { !it.matched }?.let {
                        if(slots[it.index].rearView) "Rear view guide · alignment unverified."
                        else it.lastFace?.let { face -> instruction(face,slots[it.index],frame.width.toFloat()/frame.height) }
                    } ?: "Adjust framing."
                }
                if(request!=null && desiredIndex!=null) {
                    val selected=tapFace(faces,request.first,request.second)
                    if(selected==null || faces.size>2) message="Tap one clearly visible face."
                    else {
                        val face=faces[selected]
                        val otherAssigned=updated.firstOrNull { it.index!=desiredIndex && it.lastFace!=null &&
                            kotlin.math.hypot(it.lastFace.cx-face.face.cx,it.lastFace.cy-face.face.cy)<.05f }
                        val crop=if(otherAssigned!=null) null else NativeVision.create { crop(frame,face,faces.filterIndexed { i,_ -> i!=selected }) }
                        if(crop==null) message=if(wholeBody) "Show the entire person and tap again." else "Separate people and keep the face in frame."
                        else {
                            val (image,anchorX,anchorY,faceHeight)=crop
                            created=image
                            val locked=LockedPerson(desiredIndex,image,anchorX,anchorY,faceHeight,face.face,now)
                            updated=(updated.filter { it.index!=desiredIndex }+locked).sortedBy { it.index }
                            message="Subject ${slots[desiredIndex].role} locked. " +
                                if(updated.size<slots.size) "Tap the next face." else "Move to match the ghost."
                        }
                    }
                }
                val result=updated
                val createdImage=created
                activity.runOnUiThread {
                    try { if(token!=generation || !active || isClosed) createdImage?.recycle()
                    else {
                        val fresh=SystemClock.elapsedRealtime()-now<=1500
                        val displayed=if(fresh) result else result.map { it.copy(matched=false,matchSinceMs=null) }
                        val matched=displayed.any { value -> value.matched && people.none { it.index==value.index && it.matched } }
                        publish(displayed,if(fresh) faces else emptyList())
                        if(createdImage!=null) replacement=null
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
                        people=people.map { it.copy(matched=false,matchSinceMs=null,lastFace=null) }
                        view.render(people,emptyList())
                        status="Person guidance unavailable: ${error.message ?: error.javaClass.simpleName}"
                    } } finally { busy.set(false) }
                }
            } finally { frame.recycle() }
        }
    }

    private fun detect(bitmap:Bitmap,now:Long):List<FaceBox> {
        val model=detector ?: NativeVision.create {
            FaceLandmarker.createFromOptions(activity.applicationContext,FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").setDelegate(Delegate.CPU).build())
                .setRunningMode(RunningMode.VIDEO).setNumFaces(3).setOutputFacialTransformationMatrixes(true).build())
        }.also { detector=it }
        videoTime=maxOf(videoTime+1,now)
        return BitmapImageBuilder(bitmap).build().use { image ->
            val result=model.detectForVideo(image,videoTime)
            val matrices=result.facialTransformationMatrixes().orElse(emptyList())
            result.faceLandmarks().mapIndexedNotNull { index,points ->
                if(points.isEmpty()) return@mapIndexedNotNull null
                val box=FaceBox(points.minOf { it.x() },points.minOf { it.y() },points.maxOf { it.x() },points.maxOf { it.y() },
                    matrices.getOrNull(index)?.let(analyzer::extractHeadYawDegrees)?.toFloat())
                box.takeIf { it.width>0 && it.height>.025f && it.left>=0 && it.right<=1 && it.top>=0 && it.bottom<=1 }
            }
        }
    }

    private fun track(previous:List<LockedPerson>,faces:List<FaceBox>,aspect:Float,now:Long):List<LockedPerson> {
        val assignments=assignFaces(previous.map { it.lastFace?.takeIf { _ -> now-it.lastSeenMs<=1500 } },faces,aspect)
        return previous.mapIndexed { i,person ->
            val live=assignments[i]?.let { faces[it].face }
            if(live==null) person.copy(lastFace=person.lastFace?.takeIf { now-person.lastSeenMs<=1500 },matched=false,matchSinceMs=null)
            else {
                val good=canMatch(live,slots[person.index],aspect,person.matched)
                val since=if(good) person.matchSinceMs ?: now else null
                person.copy(lastFace=live,lastSeenMs=now,matchSinceMs=since,matched=since!=null && now-since>=400)
            }
        }
    }

    private data class Cut(val image:Bitmap,val anchorX:Float,val anchorY:Float,val heightPx:Float)

    private fun crop(frame:Bitmap,face:FaceBox,others:List<FaceBox>):Cut? {
        val bodyBounds=if(wholeBody) {
            val model=body ?: BodyLandmarker(activity.applicationContext).also { body=it }
            model.observe(frame,0,floatArrayOf(0f,0f,1f,0f,0f,1f))?.fullBounds?.let {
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
            val cut=model.cut(bitmap) ?: return null
            if(BuildConfig.DEBUG) Log.d("FrameLock","PersonGhost segment ${(System.nanoTime()-start)/1e6} ms")
            return Cut(cut,(face.face.cx*frame.width-left)/bitmap.width,
                (face.face.cy*frame.height-top)/bitmap.height,face.height*frame.height)
        } finally { if(bitmap!==frame) bitmap.recycle() }
    }

    private fun publish(next:List<LockedPerson>,faces:List<FaceBox>) {
        val old=people
        people=next
        view.render(next,faces)
        for(person in old) if(next.none { it.image===person.image }) person.image.recycle()
    }

    fun close() {
        if(isClosed) return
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
