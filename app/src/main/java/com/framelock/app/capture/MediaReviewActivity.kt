package com.framelock.app.capture

import androidx.core.graphics.scale
import com.framelock.app.vision.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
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

class MediaReviewActivity : ComponentActivity() {
    companion object {
        fun intent(context: Context, file: File?) = Intent(context, MediaReviewActivity::class.java)
            .putExtra("selected", file?.name)
    }

    private lateinit var viewer: FrameLayout
    private var title by mutableStateOf("Your captures")
    private var status by mutableStateOf("Loading…")
    private var playable by mutableStateOf(false)
    private var playing by mutableStateOf(false)
    private var video: VideoView? = null
    private var allFiles by mutableStateOf(emptyList<File>())
    private var filter by mutableIntStateOf(0)
    private val files by derivedStateOf {
        when(filter) {
            1 -> allFiles.filter { it.extension=="jpg" }
            2 -> allFiles.filter { it.extension=="mp4" }
            else -> allFiles
        }
    }
    private var index by mutableIntStateOf(0)
    private var generation = 0
    private var browsing by mutableStateOf(false)
    private val fromGallery get()=intent.getStringExtra("selected")==null
    private fun leaveViewer() {
        if(!fromGallery) { finish();return }
        generation++
        video?.stopPlayback()
        video=null
        viewer.removeAllViews()
        browsing=true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        browsing=fromGallery
        viewer = FrameLayout(this)
        setContent {
            val grid=androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            LaunchedEffect(filter) { grid.scrollToItem(0) }
            androidx.activity.compose.BackHandler(!browsing && fromGallery) { leaveViewer() }
            if(browsing) GalleryGrid(files,filter,{ filter=it },grid,{finish()},{ file ->
                if(file.extension=="jpg") thumbnail(file,420) else {
                    val retriever=android.media.MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.path)
                        retriever.getScaledFrameAtTime(0,android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,420,420)
                    } finally { retriever.release() }
                }
            }) { browsing=false; show(it) }
            else StudioTheme(null, null) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoundAction(Glyph.Back, "Back") { leaveViewer() }
                        Label(title, Lime)
                    }
                    val file = files.getOrNull(index)
                    val reference = intent.getStringExtra("reference")?.takeIf {
                        file != null && file.name == intent.getStringExtra("selected")
                    }
                    var before by remember(reference) { mutableStateOf<Bitmap?>(null) }
                    LaunchedEffect(reference) {
                        before = reference?.let {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    val store = com.framelock.app.memory.FrameStore(File(filesDir, "frame-memory"))
                                    thumbnail(store.image(it))
                                }.getOrNull()
                            }
                        }
                    }
                    var compare by remember(index) { mutableStateOf(false) }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        AndroidView({ viewer }, Modifier.fillMaxSize())
                        if (compare && reference != null) AndroidView({
                            ImageView(it).apply { setBackgroundColor(android.graphics.Color.BLACK) }
                        }, Modifier.fillMaxSize(), update = { it.setImageBitmap(before) })
                    }
                    if (before != null && reference != null) Action(if (compare) "Show capture" else "Show saved reference", Glyph.Mark, false) {
                        compare = !compare
                    }
                    Column(Modifier.weight(1.25f, fill=false).verticalScroll(rememberScrollState())) {
                        Pane(if (file?.name?.startsWith("film-") == true) "Export complete" else "Take review") {
                            Body(status)
                            file?.let { media ->
                                val reference = remember(media) { CaptureSceneContext.read(media) }
                                if (reference != null) {
                                    Body("Rehearsal reference · ${reference.shot.title} · ${reference.source}")
                                    if (reference.lockedPosition != null) Body("Planned side: ${reference.shot.legalSide}. Live recorded continuity unverified.")
                                }
                            }
                            if (file?.extension=="jpg") {
                                var review by remember(index) { mutableStateOf(false) }
                                Action("Photography review",Glyph.Info,false) { review=true }
                                if (review) PhotoReview(file) { review=false }
                            }
                            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                if (index < files.lastIndex) RoundAction(Glyph.Back, "Previous") { show(index + 1) }
                                if (playable) RoundAction(if (playing) Glyph.Stop else Glyph.Play, if (playing) "Pause" else "Play", true) {
                                    video?.let { if (it.isPlaying) it.pause() else it.start(); playing = it.isPlaying }
                                }
                                if (index > 0) RoundAction(Glyph.Next, "Next") { show(index - 1) }
                            }
                            files.getOrNull(index)?.let { file ->
                                var details by remember(file) { mutableStateOf<CaptureDetails?>(null) }
                                var detailsOpen by remember(file) { mutableStateOf(false) }
                                var dismissed by remember(file) { mutableStateOf(false) }
                                LaunchedEffect(file) {
                                    details = withContext(Dispatchers.IO) { ClipRecords.read(file).captureDetails }
                                }
                                details?.let { summary ->
                                    if (!dismissed) CaptureNoticeBanner(
                                        buildCaptureNotices(summary.requested,summary.actual),
                                        { detailsOpen = true }, { dismissed = true }
                                    )
                                    Action("Capture details", primary = false) { detailsOpen = true }
                                    if (detailsOpen) CaptureDetailsPanel(summary) { detailsOpen = false }
                                }
                                var manage by remember(file) { mutableStateOf(false) }
                                Action("Save to Gallery or manage", Glyph.Settings, false) { manage=true }
                                if (manage) ManageCapture(file) { manage=false }
                                Action("Share", Glyph.Next, false) {
                                    val uri = androidx.core.content.FileProvider.getUriForFile(this@MediaReviewActivity, "$packageName.captures", file)
                                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND)
                                        .setType(if (file.extension == "mp4") "video/mp4" else "image/jpeg")
                                        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share capture"))
                                }
                            }
                            Action(if (reference != null) "Back to camera" else if(fromGallery) "Back to gallery" else "Done", Glyph.Check) { leaveViewer() }
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            allFiles = withContext(Dispatchers.IO) {
                captureFolder().listFiles().orEmpty().filter { it.extension in setOf("jpg", "mp4") && !it.name.endsWith(".part.mp4") }
                    .sortedByDescending { it.lastModified() }
            }
            if(!browsing) show(files.indexOfFirst { it.name == intent.getStringExtra("selected") }.coerceAtLeast(0))
        }
    }

    @Composable
    private fun ManageCapture(file: File, close: () -> Unit) {
        var record by remember(file) { mutableStateOf<ClipRecord?>(null) }
        var busy by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        LaunchedEffect(file) { record = withContext(Dispatchers.IO) { inspectCapture(file) } }
        fun applyChange(action: () -> ClipRecord) {
            if (busy) return
            busy=true
            lifecycleScope.launch {
                val result=withContext(Dispatchers.IO) { runCatching(action) }
                result.onSuccess {
                    record=it
                    message="Changes saved"
                }.onFailure { message="Could not save. Check free space and retry." }
                busy=false
            }
        }
        androidx.compose.ui.window.Dialog({ if (!busy) close() }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Pane("Manage capture") {
                    record?.let { clip ->
                        Body(if (clip.sceneId==null) "Unclassified · ${clip.verification}" else clip.verification)
                        if (clip.width!=null && clip.height!=null) Body("${clip.width} × ${clip.height} px")
                        Body(when (clip.decision) {
                            Decision.KEEP -> "Kept"
                            Decision.REJECT -> "Rejected · original retained"
                            Decision.UNDECIDED -> "No decision yet"
                        })
                        if (clip.gallery!=null) Body("Previously saved to Gallery")
                    }
                    if (busy) Body("Working…") else if (message.isNotEmpty()) Body(message)
                    if (confirm) {
                        Body("Delete this original from FrameLock? This cannot be undone. Gallery copies stay.")
                        Action("Delete original",primary=false,enabled=!busy) {
                            busy=true
                            video?.stopPlayback()
                            lifecycleScope.launch {
                                val result=withContext(Dispatchers.IO) {
                                    runCatching { ClipRecords.removeLocal(filesDir,file) }
                                }
                                busy=false
                                confirm=false
                                if (result.isSuccess) {
                                    close()
                                    allFiles=allFiles-file
                                    show(index.coerceAtMost(files.lastIndex).coerceAtLeast(0))
                                } else {
                                    message="Could not delete. Check whether a film project uses this take."
                                    show(index)
                                }
                            }
                        }
                        Action("Cancel",enabled=!busy) { confirm=false }
                    } else {
                        if (android.os.Build.VERSION.SDK_INT>=29) {
                            Action("Save to Gallery",enabled=!busy) {
                                applyChange { GalleryExport.save(contentResolver,file,packageName) }
                            }
                        } else Body("Use Share to save a copy on this Android version.")
                        Action("Keep",primary=false,enabled=!busy) {
                            applyChange { ClipRecords.update(file) { it.copy(decision=Decision.KEEP) } }
                        }
                        Action("Reject without deleting",primary=false,enabled=!busy) {
                            applyChange { ClipRecords.update(file) { it.copy(decision=Decision.REJECT) } }
                        }
                        Action("Delete…",primary=false,enabled=!busy) { confirm=true }
                        Action("Done",primary=false,enabled=!busy,onClick=close)
                    }
                }
            }
        }
    }

    private fun inspect(file: File): Appearance? = runCatching {
        val source = thumbnail(file)
        val small = source.scale(192,192)
        val pixels = IntArray(192*192)
        small.getPixels(pixels,0,192,0,0,192,192)
        val gray = ByteArray(pixels.size) { i ->
            val c = pixels[i]
            (((c shr 16 and 255)*77+(c shr 8 and 255)*150+(c and 255)*29) shr 8).toByte()
        }
        if (small !== source) small.recycle()
        source.recycle()
        measure(GrayAnalysisImage(192,192,gray))
    }.getOrNull()

    @Composable
    private fun PhotoReview(file: File, close: () -> Unit) {
        val candidates = remember(file) { files.filter { it.extension=="jpg" && it!=file }.take(4) }
        var compare by remember { mutableStateOf(false) }
        var results by remember(file, compare) { mutableStateOf<Map<File,Appearance>?>(null) }
        LaunchedEffect(file, compare) {
            results = withContext(Dispatchers.Default) {
                val selection = if (compare) listOf(file)+candidates else listOf(file)
                selection.mapNotNull { item -> inspect(item)?.let { item to it } }.toMap()
            }
        }
        androidx.compose.ui.window.Dialog(close) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Pane("Photography review") {
                    val data = results
                    val info = data?.get(file)
                    if (data==null) Body("Measuring image…")
                    else if (info==null) Body("Image evidence unavailable")
                    else {
                        Label("Measured · processed JPEG",Lime)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                            listOf("Center" to info.center,"Clipping" to info.highlights,"Shadows" to info.shadows).forEach { (name,value) ->
                                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.size(62.dp),contentAlignment=Alignment.Center) {
                                        androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                                            val stroke=androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(),cap=androidx.compose.ui.graphics.StrokeCap.Round)
                                            drawCircle(Paper.copy(.14f),style=stroke)
                                            drawArc(Lime,-90f,360f*value.toFloat().coerceIn(0f,1f),false,style=stroke)
                                        }
                                        Body("${(value*100).toInt()}%",Paper)
                                    }
                                    Body(name)
                                }
                            }
                        }
                        Label("Advisory · balanced light",Lime)
                        Body(info.advice(LightIntent.BALANCED) ?: "Review the lighting against your creative intent.")
                        Body("Texture can affect sharpness. Subject identity, focus, motion, alignment and composition are unverified.")
                        if (!compare && candidates.isNotEmpty()) Action(if(candidates.size==1) "Compare with another photo" else "Compare with ${candidates.size} recent photos") { compare=true }
                        if (compare && data.size>1) {
                            Label("Best frame · technical suggestion",Lime)
                            Body("Prefer less clipping, then stronger center detail. Choose the expression and framing yourself.")
                            val sorted = data.entries.sortedWith(compareBy<Map.Entry<File,Appearance>> {
                                ((it.value.highlights+it.value.shadows)*20).toInt()
                            }.thenByDescending { it.value.detail })
                            sorted.forEachIndexed { i, entry ->
                                Action((if (i==0) "Suggested · " else "")+"Photo ${files.indexOf(entry.key)+1}",primary=i==0) {
                                    close()
                                    show(files.indexOf(entry.key))
                                }
                            }
                        }
                    }
                    Action("Close",primary=false,onClick=close)
                }
            }
        }
    }

    private fun show(position: Int) {
        val token = ++generation
        video?.stopPlayback()
        video = null
        viewer.removeAllViews()
        index = position
        playing = false
        playable = false
        val file = files.getOrNull(index)
        if (file == null) {
            status = "No captures yet. Return to the camera to make your first shot."
            viewer.addView(TextView(this).apply {
                setText(com.framelock.app.R.string.first_film)
                textSize = 24f
                gravity = android.view.Gravity.CENTER
                setTextColor(com.framelock.app.FrameLockStyle.muted)
            }, FrameLayout.LayoutParams(-1, -1))
            return
        }
        val date = DateFormat.getDateTimeInstance().format(Date(file.lastModified()))
        title = "${index + 1} / ${files.size}    ·    $date"
        status = "Saved on this phone"
        if (file.extension == "mp4") {
            val player = VideoView(this)
            video = player
            viewer.addView(player, FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
            playing = false
            player.setOnPreparedListener {
                if (generation == token) {
                    playable = true
                    status = "${it.duration / 1000.0} s  ·  Saved on this phone"
                    player.seekTo(1)
                }
            }
            player.setOnCompletionListener { playing = false }
            player.setOnErrorListener { _, _, _ ->
                status = "Cannot play this file on this device"
                playable = false
                true
            }
            player.setVideoURI(Uri.fromFile(file))
        } else {
            val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
            viewer.addView(image, FrameLayout.LayoutParams(-1, -1))
            lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) { runCatching { thumbnail(file) }.getOrNull() }
                if (token == generation) {
                    if (bitmap != null) image.setImageBitmap(bitmap) else status = "Cannot decode this photo"
                }
            }
        }
    }

    private fun thumbnail(file: File,limit:Int=2048): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, opts)
        opts.inJustDecodeBounds = false
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > limit)
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        val source = checkNotNull(BitmapFactory.decodeFile(file.path, opts))
        val degrees = when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height,
            Matrix().apply { postRotate(degrees) }, true)
    }

    override fun onPause() {
        video?.pause()
        playing = false
        super.onPause()
    }

    override fun onDestroy() {
        video?.stopPlayback()
        super.onDestroy()
    }
}
