package com.framelock.app.capture

import androidx.core.content.edit
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.framelock.app.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.framelock.app.AssetShotLibrary
import com.framelock.app.ShotIllustrationView
import com.framelock.app.friendlyDescription
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class FilmProjectActivity : ComponentActivity() {
    private val projects by lazy { File(filesDir, "projects").apply { mkdirs() } }
    private val prefs by lazy { getSharedPreferences("film-library", MODE_PRIVATE) }
    private var active by mutableStateOf("film-project.json")
    private fun fileFor(id: String) = File(if (id == "film-project.json") filesDir else projects, id)
    private val store get() = ProjectStore(fileFor(active))
    private fun switchProject(id: String, film: FilmProject) {
        active = id
        prefs.edit { putString("active", id) }
        project = film
        failure = null
        target = null
    }
    private val library by lazy { AssetShotLibrary.load(assets).associateBy { it.id } }
    private var project by mutableStateOf<FilmProject?>(null)
    private var resolution by mutableIntStateOf(720)
    private var landscape by mutableStateOf(false)
    private var progress by mutableStateOf<Int?>(null)
    private var failure by mutableStateOf<String?>(null)
    private var target: String? = null
    private var exportCancellation: AtomicBoolean? = null
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val name = result.data?.getStringExtra("take")
        val id = target
        if (name != null && id != null && File(captureFolder(), name).isFile) {
            project = project?.update(id) { it.copy(takes = it.takes + name, selected = name, startMs = 0, endMs = null) }
            persist()
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        active = prefs.getString("active", active) ?: active
        project = runCatching { store.load() }.getOrNull()
        target = savedInstanceState?.getString("target")
        setContent { Timeline() }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("target", target)
        super.onSaveInstanceState(outState)
    }
    private fun persist() { project?.let(store::save) }
    private fun update(film: FilmProject) {
        project = film
        persist()
    }

    @Composable
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun Timeline() {
        val film = project
        var choosing by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf(false) }
        val percent = progress
        androidx.activity.compose.BackHandler(choosing || confirm || percent != null) {
            choosing = false
            confirm = false
        }
        if (percent != null) {
            Workspace("Creating film", { exportCancellation?.set(true) }) {
                Pane("Export · $percent%") {
                    Meter(percent / 100f)
                    Body("Keep FrameLock open while your clips are joined.")
                    Action("Cancel export", primary = false) { exportCancellation?.set(true) }
                }
            }
        } else if (film == null || choosing) {
            Workspace("Scene builder", { if (film == null) finish() else choosing = false }) {
                val saved = remember {
                    (listOf(fileFor("film-project.json")) + projects.listFiles().orEmpty())
                        .filter { it.isFile && it.extension == "json" }.sortedByDescending { it.lastModified() }
                }
                if (saved.isNotEmpty()) Label("Your projects", Lime)
                saved.forEach { file ->
                    val old = remember(file) { runCatching { ProjectStore(file).load() }.getOrNull() }
                    if (old != null) Pane(old.name) {
                        Body(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified())))
                        Action("Open · ${old.shots.count { it.selected != null }} clips", Glyph.Slate, false) {
                            switchProject(file.name, old)
                            choosing = false
                        }
                    }
                }
                Label("New project", Lime)
                FilmTemplates.entries.forEach { (name, types) ->
                    Pane(name) {
                        Body(types.joinToString("  →  ") { library[it]?.name ?: it }, Paper)
                        Body("Five shots · Aim for 5–10 seconds each.")
                        Action("Start project", Glyph.Slate) {
                            switchProject("${java.util.UUID.randomUUID()}.json", FilmTemplates.create(name))
                            persist()
                            choosing = false
                        }
                    }
                }
            }
        } else {
            val clips = film.shots.filter { it.selected != null }
            val targets=remember(film.shots.map { it.id }) { film.shots.associate { it.id to BringIntoViewRequester() } }
            val jumps=rememberCoroutineScope()
            Workspace(film.name, { finish() }, footer = {
                Action("Create My Film", Glyph.Play, enabled = clips.isNotEmpty()) { confirm = true }
            }) {
                Pane("Timeline · ${clips.size} of ${film.shots.size} captured") {
                    Meter(clips.size.toFloat() / film.shots.size)
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        film.shots.forEachIndexed { n,part ->
                            val captured=part.selected!=null
                            Column(Modifier.width(88.dp).background(if(captured) Lime else Paper.copy(.09f),RoundedCornerShape(12.dp))
                                .clickable { jumps.launch { targets.getValue(part.id).bringIntoView() } }.padding(9.dp),
                                verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                val color=if(captured) Ink else Paper
                                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                                    Label(two(n+1),color)
                                    Symbol(if(captured) Glyph.Check else Glyph.Camera,16.dp,color)
                                }
                                Label(library[part.type]?.name ?: part.type,color,10)
                            }
                        }
                    }
                    Body("Tap a shot to jump to it. Orange clips are ready.")
                    Action("Switch or create project", Glyph.Slate, false) { choosing = true }
                    failure?.let { Body(it, Coral) }
                }
                film.shots.forEachIndexed { index, shot -> key(shot.id) {
                    Box(Modifier.bringIntoViewRequester(targets.getValue(shot.id))) { Clip(film, index, shot) }
                } }
                clips.zipWithNext().forEach { (left, right) ->
                    val previous = library[left.type]
                    val next = library[right.type]
                    Pane("Cut · ${previous?.name} → ${next?.name}") {
                        cutSuggestions(previous?.defaults, next?.defaults).forEach { Body("${it.title} · ${it.reason}") }
                        var brightness by remember(left, right) { mutableStateOf("Comparing brightness…") }
                        LaunchedEffect(left, right) {
                            brightness = withContext(Dispatchers.IO) {
                                exposureCutSuggestion(
                                    CutFrameEvidence.luma(File(captureFolder(), left.selected!!), left.endMs?.minus(1), true),
                                    CutFrameEvidence.luma(File(captureFolder(), right.selected!!), right.startMs, false)
                                ).let { "${it.title} · ${it.reason}" }
                            }
                        }
                        Label("Lighting / Exposure Match", Lime)
                        Body(brightness)
                        var face by remember(left, right) { mutableStateOf("Checking edge-frame faces…") }
                        LaunchedEffect(left, right) {
                            face = withContext(Dispatchers.Default) {
                                CutFrameEvidence.faces(applicationContext, File(captureFolder(), left.selected!!),
                                    left.endMs?.minus(1), File(captureFolder(), right.selected!!), right.startMs)
                                    .let { "${it.title} · ${it.reason}" }
                            }
                        }
                        Label("Face framing / head orientation", Lime)
                        Body(face)
                        Body("Subject identity and spatial continuity across clips: Not verified.")
                    }
                }

            }
            if (confirm) androidx.compose.ui.window.Dialog({ confirm = false }) {
                Pane("Automatic rough cut") {
                    Body("Export ${clips.size} selected ${if (clips.size == 1) "clip" else "clips"} in timeline order. Empty shots are skipped. Your original clips stay on this phone.")
                    Action("Portrait · 9:16", primary = !landscape) { landscape = false }
                    Action("Landscape · 16:9", primary = landscape) { landscape = true }
                    Body("Full source framing is preserved. Clips with a different aspect ratio may have black bars.")
                    listOf(720, 1080).forEach { width ->
                        val dimensions = if (landscape) "${width * 16 / 9} × $width" else "$width × ${width * 16 / 9}"
                        Action(dimensions, primary = width == resolution) { resolution = width }
                    }
                    Action("Export MP4", Glyph.Play) { confirm = false; export(film) }
                    Action("Back to timeline", primary = false) { confirm = false }
                }
            }
        }
    }

    @Composable
    private fun Clip(film: FilmProject, index: Int, shot: ProjectShot) {
        val type = library[shot.type]
        var edit by remember(shot) { mutableStateOf(false) }
        var replace by remember(shot) { mutableStateOf(false) }
        fun change(value: ProjectShot) = update(film.update(shot.id) { value })
        Pane("${two(index + 1)} · ${type?.name ?: shot.type}") {
            val selected = shot.selected
            if (selected != null) {
                val file = File(captureFolder(), selected)
                var bitmap by remember(shot) { mutableStateOf<android.graphics.Bitmap?>(null) }
                LaunchedEffect(shot) {
                    bitmap = withContext(Dispatchers.IO) {
                        runCatching {
                            val retriever = android.media.MediaMetadataRetriever()
                            try { retriever.setDataSource(file.path); retriever.getFrameAtTime(shot.startMs * 1000) }
                            finally { retriever.release() }
                        }.getOrNull()
                    }
                }
                AndroidView({ ImageView(it) }, Modifier.fillMaxWidth().height(144.dp), update = { it.setImageBitmap(bitmap) })
                Action("Preview", Glyph.Play, false) { startActivity(MediaReviewActivity.intent(this@FilmProjectActivity, file)) }
            } else key(shot.type) {
                AndroidView({ ShotIllustrationView(it, shot.type) }, Modifier.fillMaxWidth().height(112.dp))
            }
            type?.let { Body(friendlyDescription(it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    Action(if (selected == null) "Capture" else "Retake", Glyph.Camera) {
                        target = shot.id
                        capture.launch(Intent(this@FilmProjectActivity, CaptureActivity::class.java)
                            .putExtra("coachShot", shot.type).putExtra("projectCapture", true))
                    }
                }
                if (index > 0) RoundAction(Glyph.Back, "Move earlier") { update(film.move(index, -1)) }
                if (index < film.shots.lastIndex) RoundAction(Glyph.Next, "Move later") { update(film.move(index, 1)) }
            }
            var browsing by remember { mutableStateOf(false) }
            if (selected == null) Action(if (browsing) "Close gallery" else "Use saved video", primary = false) { browsing = !browsing }
            if (browsing && selected == null) {
                val videos = remember { captureFolder().listFiles().orEmpty().filter { it.extension == "mp4" && !it.name.endsWith(".part.mp4") }.sortedByDescending { it.lastModified() } }
                if (videos.isEmpty()) Body("Record a video in Camera first.")
                videos.forEach { file ->
                    Action(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(file.lastModified())), Glyph.Play, false) {
                        change(shot.copy(selected = file.name, takes = (shot.takes + file.name).distinct(), startMs = 0, endMs = null))
                    }
                }
            }
            Action(if (edit) "Done" else "Edit shot · ${shot.takes.size} ${if (shot.takes.size == 1) "take" else "takes"}", Glyph.Settings, false) { edit = !edit }
            if (edit) {
                shot.takes.forEachIndexed { i, name ->
                    Action("Take ${i + 1}", primary = selected == name) {
                        change(shot.copy(selected = name, startMs = 0, endMs = null))
                    }
                }
                if (selected != null) {
                    var start by remember { mutableStateOf(shot.startMs.toString()) }
                    var end by remember { mutableStateOf(shot.endMs?.toString().orEmpty()) }
                    Field("Start · ms", start) { start = it }
                    Field("End · ms or blank", end) { end = it }
                    val a = start.toLongOrNull() ?: -1
                    val b = end.toLongOrNull()
                    Action("Apply trim", enabled = a >= 0 && (end.isBlank() || b != null && b > a)) {
                        change(shot.copy(startMs = a, endMs = b))
                    }
                    Action("Remove from cut", primary = false) { change(shot.copy(selected = null, startMs = 0, endMs = null)) }
                }
                Action("Replace technique", primary = false) { replace = !replace }
                if (replace) library.values.filter { it.guidanceLevel != com.framelock.core.model.GuidanceLevel.REFERENCE }.forEach {
                    Action(it.name, primary = false) { change(ProjectShot(shot.id, it.id)) }
                }
            }
        }
    }
    override fun onDestroy() {
        exportCancellation?.set(true)
        super.onDestroy()
    }
    private fun export(film: FilmProject) {
        if (exportCancellation != null) return
        val clips = film.shots.mapNotNull { shot -> shot.selected?.let { RoughCut.Clip(File(captureFolder(), it), shot.startMs, shot.endMs) } }
        if (clips.isEmpty()) { Toast.makeText(this, "Capture at least one take", Toast.LENGTH_SHORT).show(); return }
        val cancelled = AtomicBoolean()
        exportCancellation = cancelled
        progress = 0
        failure = null
        val output = File(captureFolder(), "film-${System.currentTimeMillis()}.mp4")
        RoughCut.export(this, clips, output, cancelled::get, { p -> progress = p }, width = resolution, landscape = landscape) callback@ { result ->
            exportCancellation = null
            if (isDestroyed) return@callback
            progress = null
            result.onSuccess { startActivity(MediaReviewActivity.intent(this, output)) }.onFailure {
                failure = if (cancelled.get()) "Export cancelled" else it.message ?: "Export failed"
            }
        }
    }
}
