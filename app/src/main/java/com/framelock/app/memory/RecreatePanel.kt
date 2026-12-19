package com.framelock.app.memory

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import com.framelock.app.Experience
import com.framelock.app.experience
import com.framelock.app.FrameLockStyle
import com.framelock.app.styledText
import com.framelock.app.capture.control
import com.framelock.app.capture.studioPrimary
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
import kotlin.math.roundToInt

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
                status.setTextColor(Color.LTGRAY)
                status.text="Alignment uncertain · Waiting for fresh camera evidence"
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
    val panel = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        background = com.framelock.app.FrameLockStyle.rounded(0xe61c2224.toInt(), 22f)
        setPadding(8,8,8,8)
        visibility = View.GONE
    }
    private val title = TextView(activity).apply { text = "Frame Memory"; setTextColor(com.framelock.app.FrameLockStyle.blue); textSize=16f }
    private val thumbnail = ImageView(activity).apply { scaleType=ImageView.ScaleType.FIT_CENTER }
    private val status = TextView(activity).apply { textSize=16f; setTextColor(Color.LTGRAY); text="Save this view or open a saved frame" }
    private val opacity = SeekBar(activity).apply {
        max=100; progress=45
        setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, value: Int, user: Boolean) {
                ghostOpacity=value/100f
                ghost.alpha=ghostOpacity
            }
            override fun onStartTrackingTouch(bar: SeekBar?)=Unit
            override fun onStopTrackingTouch(bar: SeekBar?)=Unit
        })
    }
    private val dp = activity.resources.displayMetrics.density
    private fun row(vararg buttons: Pair<String, () -> Unit>, primary: Boolean = false) {
        panel.addView(LinearLayout(activity).apply {
            for ((name, action) in buttons) {
                if (primary) studioPrimary(name, action) else control(name, action)
            }
        })
    }
    init {
        panel.setPadding((12 * dp).toInt(), (12 * dp).toInt(), (12 * dp).toInt(), (8 * dp).toInt())
        panel.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(thumbnail, LinearLayout.LayoutParams((80 * dp).toInt(), (62 * dp).toInt()))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                addView(styledText(activity, "FRAME MEMORY", 11f, FrameLockStyle.blue, true))
                addView(title.apply { textSize = 18f; setTextColor(FrameLockStyle.white) })
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = (12 * dp).toInt() })
        })
        panel.addView(status.apply {
            setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
            background = FrameLockStyle.rounded(FrameLockStyle.surface, 18f)
        })
        row("Save this view" to { request("lock") }, primary = true)
        row("Saved frames" to ::library, "Done" to exit)
        panel.addView(styledText(activity, "ALIGN THE SAVED FRAME", 11f, FrameLockStyle.blue, true))
        row("Live" to { ghost.alpha = 0f }, "Blend" to { ghost.alpha = ghostOpacity }, "Reference" to { ghost.alpha = 1f })
        panel.addView(opacity)
        panel.addView(CheckBox(activity).apply {
            text = "Vibrate when aligned"
            setTextColor(FrameLockStyle.muted)
            setOnCheckedChangeListener { _, enabled -> vibrateOnMatch = enabled }
        })
        val stillAction = (if (cleanShutter == null) "Save a still" else "Take photo") to {
            if (cleanShutter == null) request("save") else cleanShutter.invoke()
        }
        if (activity.experience() == Experience.PRO) row("Mark subject" to ::markSubject)
        row(stillAction, primary = true)
    }    fun show() {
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
                status.setTextColor(Color.LTGRAY)
                status.text="Spatial tracking changed · Waiting for visual alignment"
                stability=AlignmentStability()
                alignedPreviously=false
            }
        }
    }
    private fun request(action: String) {
        if(!active || pending!=null) return
        pending=action
        status.text="Waiting for camera image…"
        val token=generation
        panel.postDelayed({
            if(active && generation==token && pending==action) {
                pending=null
                status.text="Camera image unavailable. Hold steady and try again."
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
                status.setTextColor(Color.LTGRAY)
                status.text="Alignment paused while phone is hot"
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
                                post(token) { status.text="Saved AR analysis image in Review" }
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
                    status.text=if(features.size<30) "Saved · Low visual texture" else "Reference saved"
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
                                    status.setTextColor(when {
                                        filtered.withinTolerance -> 0xff42d681.toInt()
                                        filtered.score!=null -> 0xffffba32.toInt()
                                        else -> Color.LTGRAY
                                    })
                                    status.text = if (activity.experience() == Experience.PRO) {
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
                    post(token) { status.text="Frame Memory error: ${e.message ?: e.javaClass.simpleName}" }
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
        title.text=memory.name + "\n" + memory.imageKind
        referenceBitmap=bitmap
        thumbnail.setImageBitmap(bitmap)
        ghost.setImageBitmap(bitmap)
        ghost.subject=memory.subject
        ghost.visibility=View.VISIBLE
        ghost.alpha=ghostOpacity
        status.setTextColor(Color.LTGRAY)
        status.text="Waiting for alignment"
    }
    private fun markSubject() {
        val memory=selected ?: return
        val bitmap=referenceBitmap ?: return
        val selection=SubjectSelection(activity,bitmap,memory.subject)
        val wrapper=FrameLayout(activity).apply {
            addView(selection,FrameLayout.LayoutParams(-1,(activity.resources.displayMetrics.heightPixels*0.45).toInt()))
        }
        AlertDialog.Builder(activity).setTitle("Mark the subject").setView(wrapper)
            .setPositiveButton("Save region") { _,_->
                val region=selection.region
                if(region==null || !region.valid()) status.text="Select a region at least 10% of image width and height"
                else runCatching { store.subject(memory,region) }.onSuccess {
                    selected=it; ghost.subject=region; stability=AlignmentStability(); status.text="Subject region saved"
                }.onFailure { status.text="Could not save subject region" }
            }.setNegativeButton("Cancel",null).show()
    }
    private fun library() {
        val entries=store.list()
        if(entries.isEmpty()) { status.text="No saved frames yet. Save the current view to start."; return }
        AlertDialog.Builder(activity).setTitle("Saved frames").setItems(entries.map { it.name }.toTypedArray()) { _, index ->
            val item=entries[index]
            AlertDialog.Builder(activity).setTitle(item.name).setItems(arrayOf("Open","Rename","Delete")) { _, action ->
                when(action) {
                    0 -> open(item)
                    1 -> {
                        val text=EditText(activity).apply { setText(item.name) }
                        AlertDialog.Builder(activity).setTitle("Rename reference").setView(text)
                            .setPositiveButton("Save") { _,_-> runCatching { store.rename(item,text.text.toString()) }
                                .onSuccess { if(selected?.id==it.id) { selected=it; title.text=it.name } }
                                .onFailure { status.text="Rename failed" } }.setNegativeButton("Cancel",null).show()
                    }
                    2 -> AlertDialog.Builder(activity).setMessage("Delete this saved reference?")
                        .setPositiveButton("Delete") { _,_-> runCatching { store.delete(item.id) }.onSuccess {
                            if(selected?.id==item.id) { selected=null; descriptors=emptyList(); ghost.visibility=View.GONE
                                thumbnail.setImageDrawable(null); title.text="Frame Memory"; status.text="Saved frame removed" }
                        }.onFailure { status.text="Delete failed" } }.setNegativeButton("Cancel",null).show()
                }
            }.show()
        }.setNegativeButton("Close",null).show()
    }
    private fun open(item: FrameMemory) {
        val token=++generation
        status.text="Opening reference…"
        worker.execute {
            try {
                val bitmap=checkNotNull(BitmapFactory.decodeFile(store.image(item.id).path)) { "Reference image missing or damaged" }
                val features=FrameFeatures.extract(bitmap.gray())
                post(token) { select(item,bitmap,features) }
            } catch(e:Exception) { post(token) { status.text=e.message ?: "Reference unavailable" } }
        }
    }
}
