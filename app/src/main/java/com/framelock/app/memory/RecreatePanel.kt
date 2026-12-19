package com.framelock.app.memory

import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.ui.*

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import com.framelock.app.Experience
import com.framelock.app.experience
import com.framelock.app.capture.LocalMedia
import com.framelock.app.capture.Mode
import com.framelock.core.continuity.*
import com.framelock.core.model.FrameMemory
import com.framelock.core.model.Vec2
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class RecreatePanel(
    private val activity: ComponentActivity,
    private val exit: () -> Unit,
    private val cleanShutter: (() -> Unit)? = null
) {
    private val store = FrameStore(File(activity.filesDir,"frame-memory"))
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    @Volatile private var active = false
    @Volatile private var generation = 0
    @Volatile private var pending: String? = null
    @Volatile private var selected: FrameMemory? = null
    @Volatile private var liveEpoch: String? = null
    @Volatile private var descriptors = emptyList<FrameFeature>()
    private var next = 0L
    private var stability = AlignmentStability()
    private var lastUpdate = 0L
    private val watchdog = object : Runnable {
        override fun run() {
            if (!active) return
            if (selected != null && pending == null && lastUpdate > 0 &&
                SystemClock.elapsedRealtime()-lastUpdate > 1500) {
                tint = Muted
                status="Alignment uncertain · Waiting for fresh camera evidence"
                stability=AlignmentStability()
            }
            panel.postDelayed(this,500)
        }
    }
    private var ghostOpacity = 0.45f
    private var referenceBitmap: Bitmap? = null
    private var vibrateOnMatch = false
    private var alignedPreviously = false
    val ghost = ReferenceGhost(activity).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
        isClickable = false
    }
    fun spatialTarget(epoch: String) = selected?.spatial?.takeIf {
        it.sessionId == epoch && it.tracking == com.framelock.core.model.TrackingState.TRACKING &&
            it.position.size == 3 && it.quaternion.size == 4
    }
    val referenceId get() = selected?.id
    private var title by mutableStateOf("Frame Memory")
    private var status by mutableStateOf("Save this view or open a saved frame")
    private var tint by mutableStateOf(Muted)
    private var thumbnail by mutableStateOf<Bitmap?>(null)
    private var entries by mutableStateOf<List<FrameMemory>?>(null)
    private var removing by mutableStateOf<String?>(null)
    val panel = androidx.compose.ui.platform.ComposeView(activity).apply {
        visibility = View.GONE
        setContent {
            Column(Modifier.fillMaxWidth().heightIn(max = 310.dp).verticalScroll(rememberScrollState())) {
                Pane(title) {
                    Body(status, tint)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Action("Save view") { request("lock") } }
                        Box(Modifier.weight(1f)) { Action("Library", primary = false) { entries = store.list() } }
                        RoundAction(Glyph.Close, "Done", onClick = exit)
                    }
                    Action(if (cleanShutter == null) "Save a still" else "Take photo", Glyph.Camera) {
                        if (cleanShutter == null) request("save") else cleanShutter.invoke()
                    }
                    thumbnail?.let { image ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AndroidView({ ImageView(it) }, Modifier.size(58.dp), update = { it.setImageBitmap(image) })
                            listOf("Live" to 0f, "Blend" to ghostOpacity, "Saved" to 1f).forEach { (name, alpha) ->
                                Box(Modifier.weight(1f)) { Action(name, primary = false) { ghost.alpha = alpha } }
                            }
                        }
                        var level by remember { mutableFloatStateOf(ghostOpacity) }
                        androidx.compose.material3.Slider(level, { level = it; ghostOpacity = it; ghost.alpha = it })
                        var vibrate by remember { mutableStateOf(vibrateOnMatch) }
                        Action(if (vibrate) "Vibration on" else "Vibrate when aligned", primary = false) {
                            vibrate = !vibrate
                            vibrateOnMatch = vibrate
                        }
                        if (activity.experience() == Experience.PRO) Action("Mark subject", primary = false, onClick = ::markSubject)
                    }
                }
            }
            entries?.let { frames ->
                androidx.compose.ui.window.Dialog({ entries = null }) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Pane("Saved frames") {
                            if (frames.isEmpty()) Body("Save a view to begin.")
                            frames.forEach { item -> key(item.id) {
                                var name by remember { mutableStateOf(item.name) }
                                val photo by produceState<Bitmap?>(null) {
                                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        BitmapFactory.decodeFile(store.image(item.id).path)
                                    }
                                }
                                AndroidView({ ImageView(it) }, Modifier.fillMaxWidth().height(108.dp), update = { it.setImageBitmap(photo) })
                                Field("Reference name", name) { name = it }
                                Action("Recreate") { entries = null; open(item) }
                                Action("Rename", primary = false, enabled = name.isNotBlank() && name != item.name) {
                                    runCatching { store.rename(item, name) }.onSuccess {
                                        if (selected?.id == it.id) { selected = it; title = it.name }
                                        entries = store.list()
                                    }.onFailure { status = "Rename failed"; entries = null }
                                }
                                Action(if (removing == item.id) "Confirm deletion" else "Delete", primary = false) {
                                    if (removing != item.id) removing = item.id else {
                                        runCatching { store.delete(item.id) }.onSuccess {
                                            if (selected?.id == item.id) {
                                                generation++
                                                selected = null
                                                descriptors = emptyList()
                                                ghost.visibility = View.GONE
                                                thumbnail = null
                                                title = "Frame Memory"
                                                status = "Saved frame removed"
                                            }
                                        }.onFailure { status = "Delete failed" }
                                        removing = null
                                        entries = null
                                    }
                                }
                            } }
                            Action("Close", primary = false) { entries = null }
                        }
                    }
                }
            }
        }
    }
    fun show() {
        if(active) return
        active=true
        generation++
        stability=AlignmentStability()
        alignedPreviously=false
        panel.visibility=View.VISIBLE
        ghost.visibility=if(selected==null) View.GONE else View.VISIBLE
        lastUpdate=SystemClock.elapsedRealtime()
        panel.postDelayed(watchdog,500)
    }
    fun hide() {
        entries = null
        removing = null
        active=false
        generation++
        pending=null
        panel.visibility=View.GONE
        ghost.visibility=View.GONE
        panel.removeCallbacks(watchdog)
    }
    fun close() { hide(); worker.shutdown() }
    fun trackingEpoch(id: String) {
        if(liveEpoch==id) return
        val previous=liveEpoch
        liveEpoch=id
        if(previous!=null) activity.runOnUiThread {
            if(active && liveEpoch==id) {
                tint = Muted
                status="Spatial tracking changed · Waiting for visual alignment"
                stability=AlignmentStability()
                alignedPreviously=false
            }
        }
    }
    private fun request(action: String) {
        if(!active || pending!=null) return
        pending=action
        status="Waiting for camera image…"
        val token=generation
        panel.postDelayed({
            if(active && generation==token && pending==action) {
                pending=null
                status="Camera image unavailable. Hold steady and try again."
            }
        },2500)
    }
    fun offer(copy: () -> (() -> ReferenceInput)?) {
        if(!active || (pending==null && selected==null)) return
        val now=SystemClock.elapsedRealtime()
        if(pending==null && now<next) return
        val thermal=if(android.os.Build.VERSION.SDK_INT>=29)
            (activity.getSystemService(android.os.PowerManager::class.java)?.currentThermalStatus ?: 0) else 0
        if(pending==null && thermal>=4) {
            next=now+1000
            activity.runOnUiThread { if(active) {
                lastUpdate=now
                stability=AlignmentStability()
                tint = Muted
                status="Alignment paused while phone is hot"
            } }
            return
        }
        if(pending==null && now<next) return
        if(!busy.compareAndSet(false,true)) return
        next=now+if(thermal>=2) 500 else 200
        val token=generation
        val action=pending
        val reference=selected
        val cached=descriptors
        val input=try { copy() } catch(_: Exception) { null }
        if(input==null) { busy.set(false); return }
        if(action!=null) pending=null
        try {
            worker.execute {
                try {
                    val start=SystemClock.elapsedRealtime()
                    val frame=input()
                    try {
                        if(token!=generation || !active) return@execute
                        if(action!=null) {
                            val bytes=ByteArrayOutputStream().use {
                                check(frame.bitmap.compress(Bitmap.CompressFormat.JPEG,94,it))
                                it.toByteArray()
                            }
                            if(action=="save") {
                                val media=LocalMedia(activity.applicationContext,Mode.PHOTO)
                                check(media.available>32L*1024*1024+bytes.size) { "Free up storage" }
                                media.pending.writeBytes(bytes)
                                media.finish()
                                post(token) { status="Saved AR analysis image in Review" }
                            } else {
                                val id=UUID.randomUUID().toString()
                                val memory=FrameMemory(id,"Frame ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date())}",
                                    System.currentTimeMillis(),frame.bitmap.width,frame.bitmap.height,frame.timestampNs,
                                    frame.spatial,frame.intrinsics,frame.cameraId,frame.context,frame.kind)
                                val features=FrameFeatures.extract(frame.bitmap.gray())
                                store.save(memory,bytes)
                                val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size)
                                post(token) {
                                    select(memory,bitmap,features)
                    status=if(features.size<30) "Saved · Low visual texture" else "Reference saved"
                                }
                            }
                        } else if(reference!=null) {
                            val comparable= reference.cameraId==null || frame.cameraId==null || reference.cameraId==frame.cameraId
                            val ratio=reference.width.toDouble()/reference.height
                            val liveRatio=frame.bitmap.width.toDouble()/frame.bitmap.height
                            val features=if(comparable && kotlin.math.abs(ratio/liveRatio-1)<0.04)
                                FrameFeatures.extract(frame.bitmap.gray()) else emptyList()
                            val visual=FrameFeatures.match(cached,features)
                            val subject=reference.subject?.let {
                                subjectAlignment(it,reference.width,reference.height,cached,features)
                            }
                            val spatial=spatialError(reference.spatial,frame.spatial)
                            val result=frameAlignment(spatial,visual,subject)
                            val pair=reference.context?.scene?.dialoguePair()
                            val side=reference.context?.legalSide
                            val livePosition=frame.spatial?.position
                            val line=if(spatial!=null && pair!=null && side!=null && livePosition!=null) {
                                ActionLine.signedDistanceToLegalSide(pair,Vec2(livePosition[0],livePosition[2]),side)
                            } else null
                            post(token) {
                                if(selected?.id==reference.id &&
                                    (frame.spatial==null || liveEpoch==frame.spatial.sessionId)) {
                                    lastUpdate=SystemClock.elapsedRealtime()
                                    val filtered=stability.update(result,now)
                                    if(filtered.withinTolerance && !alignedPreviously && vibrateOnMatch)
                                        panel.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    alignedPreviously=filtered.withinTolerance
                                    tint = androidx.compose.ui.graphics.Color(when {
                                        filtered.withinTolerance -> 0xff42d681.toInt()
                                        filtered.score!=null -> 0xffffba32.toInt()
                                        else -> Color.LTGRAY
                                    })
                                    status = if (activity.experience() == Experience.PRO) {
                                        listOfNotNull(filtered.mode,
                                            filtered.score?.let { "Match $it% · ${filtered.confidence} confidence" },
                                            filtered.instruction,
                                            frame.spatial?.let { "Tracking · ${it.tracking.name.lowercase()}" },
                                            visual?.let { "${it.inliers}/${it.matches} verified feature matches" },
                                            if(reference.subject!=null) if(subject!=null) "Marked region measured" else "Marked region unverified" else null,
                                            if(line!=null) if(line>=0) "Saved action line · legal side" else "Saved action line · crossed" else null,
                                            if(spatial==null) "Spatial tracking unavailable for this reference" else null
                                        ).joinToString("\n")
                                    } else when {
                                        filtered.withinTolerance -> "This view is close to your saved frame."
                                        filtered.score != null -> filtered.instruction ?: "Move slowly until the saved frame lines up."
                                        else -> "Alignment not verified yet. Hold steady and try again."
                                    }
                                }
                            }
                        }
                    } finally { frame.bitmap.recycle() }
                    if(com.framelock.app.BuildConfig.DEBUG) android.util.Log.d("FrameLock","Frame Memory workMs=${SystemClock.elapsedRealtime()-start}")
                } catch(e:Exception) {
                    post(token) { status="Frame Memory error: ${e.message ?: e.javaClass.simpleName}" }
                } finally { busy.set(false) }
            }
        } catch(_:java.util.concurrent.RejectedExecutionException) { busy.set(false) }
    }
    private fun post(token:Int, block:()->Unit) {
        activity.runOnUiThread { if(active && token==generation && !activity.isDestroyed) block() }
    }
    private fun select(memory: FrameMemory, bitmap: Bitmap, features: List<FrameFeature>) {
        selected=memory
        lastUpdate=SystemClock.elapsedRealtime()
        descriptors=features
        stability=AlignmentStability()
        alignedPreviously=false
        title=memory.name + "\n" + memory.imageKind
        referenceBitmap=bitmap
        thumbnail = bitmap
        ghost.setImageBitmap(bitmap)
        ghost.subject=memory.subject
        ghost.visibility=View.VISIBLE
        ghost.alpha=ghostOpacity
        tint = Muted
        status="Waiting for alignment"
    }
    private fun markSubject() {
        val memory=selected ?: return
        val bitmap=referenceBitmap ?: return
        val selection=SubjectSelection(activity,bitmap,memory.subject)
        activity.studioDialog("Mark the subject") { dismiss ->
            AndroidView({ selection }, Modifier.fillMaxWidth().height(280.dp))
            Action("Save region") {
                val region = selection.region
                if (region == null || !region.valid()) status = "Select a region at least 10% of image width and height"
                else runCatching { store.subject(memory, region) }.onSuccess {
                    selected = it
                    ghost.subject = region
                    stability = AlignmentStability()
                    status = "Subject region saved"
                }.onFailure { status = "Could not save subject region" }
                dismiss()
            }
            Action("Cancel", primary = false, onClick = dismiss)
        }
    }
    private fun open(item: FrameMemory) {
        val token=++generation
        status="Opening reference…"
        worker.execute {
            try {
                val bitmap=checkNotNull(BitmapFactory.decodeFile(store.image(item.id).path)) { "Reference image missing or damaged" }
                val features=FrameFeatures.extract(bitmap.gray())
                post(token) { select(item,bitmap,features) }
            } catch(e:Exception) { post(token) { status=e.message ?: "Reference unavailable" } }
        }
    }
}
