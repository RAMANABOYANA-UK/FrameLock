package com.framelock.app.capture

import android.app.AlertDialog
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
    private val store by lazy { ProjectStore(File(filesDir, "film-project.json")) }
    private val library by lazy { AssetShotLibrary.load(assets).associateBy { it.id } }
    private var project: FilmProject? = null
    private var target: String? = null
    private var exportCancellation: AtomicBoolean? = null
    private val capture = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val name = result.data?.getStringExtra("take")
        val id = target
        if (name != null && id != null && File(captureFolder(), name).isFile) {
            project = project?.update(id) { it.copy(takes = it.takes + name, selected = name, startMs = 0, endMs = null) }
            persist()
        }
        show()
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        project = runCatching { store.load() }.getOrNull()
        target = state?.getString("target")
        show()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("target", target)
        super.onSaveInstanceState(outState)
    }
    private fun persist() { project?.let(store::save) }
    private fun show() {
        val root = cameraRoot()
        root.studioHeader("Cinematic projects") { finish() }
        val dp = resources.displayMetrics.density
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(-1, 0, 1f))
        fun LinearLayout.button(label: String, action: () -> Unit) {
            addView(LinearLayout(this@FilmProjectActivity).apply { control(label, action) })
        }
        val film = project
        if (film == null) {
            content.caption("Choose your story").apply { textSize = 23f; setTextColor(com.framelock.app.FrameLockStyle.blue) }
            FilmTemplates.entries.forEach { (name, types) ->
                val tile = content.studioCard()
                tile.caption(name).apply { textSize = 19f }
                tile.addView(ShotIllustrationView(this, types.first()), LinearLayout.LayoutParams(-1, (120 * dp).toInt()))
                tile.caption("Five shots · 25–50 seconds")
                tile.addView(LinearLayout(this).apply {
                    studioPrimary("Start project") { project = FilmTemplates.create(name); persist(); show() }
                })
            }
            return
        }
        val summary = content.studioCard()
        summary.caption(film.name).apply { textSize = 23f }
        val captured = film.shots.count { it.selected != null }
        summary.caption("$captured of ${film.shots.size} shots captured").setTextColor(com.framelock.app.FrameLockStyle.blue)
        summary.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = film.shots.size
            progress = captured
        }, LinearLayout.LayoutParams(-1, (8 * dp).toInt()))
        summary.caption("Aim for 5–10 seconds per shot.")
        film.shots.forEachIndexed { index, shot ->
            val card = content.studioCard()
            val type = library[shot.type]
            card.caption("SHOT ${index + 1}  ·  ${type?.name ?: shot.type}").apply {
                textSize = 18f
                setTextColor(com.framelock.app.FrameLockStyle.blue)
            }
            val selected = shot.selected
            if (selected != null) {
                val image = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                card.addView(image, LinearLayout.LayoutParams(-1, (150 * dp).toInt()))
                val file = File(captureFolder(), selected)
                Thread {
                    val bitmap = runCatching {
                        android.media.MediaMetadataRetriever().let { r ->
                            try { r.setDataSource(file.path); r.getFrameAtTime(0) } finally { r.release() }
                        }
                    }.getOrNull()
                    runOnUiThread { image.setImageBitmap(bitmap) }
                }.start()
                card.button("Play selected take") { startActivity(MediaReviewActivity.intent(this, file)) }
                card.button("Choose preferred take") {
                    AlertDialog.Builder(this).setItems(shot.takes.mapIndexed { i, _ -> "Take ${i + 1}" }.toTypedArray()) { _, i ->
                        project = project?.update(shot.id) { it.copy(selected = shot.takes[i], startMs = 0, endMs = null) }; persist(); show()
                    }.show()
                }
                card.button("Trim · ${shot.startMs} ms to ${shot.endMs ?: "end"}") {
                    val input = EditText(this).apply { hint = "Start ms, end ms (optional)"; setText("${shot.startMs},${shot.endMs ?: ""}") }
                    AlertDialog.Builder(this).setTitle("Trim video").setView(input).setPositiveButton("Save") { _, _ ->
                        val fields = input.text.toString().split(",")
                        val start = fields.firstOrNull()?.trim()?.toLongOrNull()
                        val end = fields.getOrNull(1)?.trim()?.toLongOrNull()
                        if (start != null && start >= 0 && (end == null || end > start)) {
                            project = project?.update(shot.id) { it.copy(startMs = start, endMs = end) }; persist(); show()
                        }
                    }.setNegativeButton("Cancel", null).show()
                }
                card.button("Remove selected take from project") {
                    project = project?.update(shot.id) { it.copy(selected = null, startMs = 0, endMs = null) }; persist(); show()
                }
            } else card.addView(ShotIllustrationView(this, shot.type), LinearLayout.LayoutParams(-1, (150 * dp).toInt()))
            type?.let { card.caption(friendlyDescription(it)) }
            card.addView(LinearLayout(this).apply {
                studioPrimary(if (selected == null) "Capture" else "Retake") {
                    target = shot.id
                    capture.launch(Intent(this@FilmProjectActivity, CaptureActivity::class.java)
                        .putExtra("coachShot", shot.type).putExtra("projectCapture", true))
                }
                control("↑") { project = project?.move(index, -1); persist(); show() }
                control("↓") { project = project?.move(index, 1); persist(); show() }
            })
            card.button("Replace shot type") {
                val types = library.values.filter { it.guidanceLevel != com.framelock.core.model.GuidanceLevel.REFERENCE }
                AlertDialog.Builder(this).setItems(types.map { it.name }.toTypedArray()) { _, i ->
                    project = project?.update(shot.id) { it.copy(type = types[i].id, selected = null, takes = emptyList(), startMs = 0, endMs = null) }; persist(); show()
                }.show()
            }
        }
        content.caption("Cut suggestions · advisory").apply { setTextColor(com.framelock.app.FrameLockStyle.blue); textSize = 18f }
        film.shots.filter { it.selected != null }.zipWithNext().forEach { (left, right) ->
            val previous = library[left.type]
            val next = library[right.type]
            content.caption("${previous?.name ?: left.type} → ${next?.name ?: right.type}")
            cutSuggestions(previous?.defaults, next?.defaults).forEach { suggestion ->
                content.caption("${suggestion.title}: ${suggestion.reason}")
            }
            val appearance = content.caption("Comparing edge-frame brightness…")
            Thread {
                val leftFile = File(captureFolder(), checkNotNull(left.selected))
                val rightFile = File(captureFolder(), checkNotNull(right.selected))
                val result = exposureCutSuggestion(
                    CutFrameEvidence.luma(leftFile, left.endMs?.minus(1), true),
                    CutFrameEvidence.luma(rightFile, right.startMs, false))
                runOnUiThread { appearance.text = "${result.title}: ${result.reason}" }
            }.start()
        }
        root.addView(LinearLayout(this).apply {
            studioPrimary("Create My Film") { export(film) }.apply {
                isEnabled = captured > 0
                alpha = if (isEnabled) 1f else .45f
            }
        })
        content.button("New project") { AlertDialog.Builder(this).setMessage("Replace the current project? Captured videos remain in your gallery.")
            .setPositiveButton("Replace") { _, _ ->
                AlertDialog.Builder(this).setItems(FilmTemplates.entries.keys.toTypedArray()) { _, i ->
                    project = FilmTemplates.create(FilmTemplates.entries.keys.elementAt(i)); persist(); show()
                }.show()
            }.setNegativeButton("Cancel", null).show() }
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
        val dialog = android.app.ProgressDialog(this).apply {
            setTitle("Creating film"); setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
            max = 100; setCancelable(false); setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Cancel") { _, _ -> cancelled.set(true) }; show()
        }
        val output = File(captureFolder(), "film-${System.currentTimeMillis()}.mp4")
        RoughCut.export(this, clips, output, cancelled::get, { p -> dialog.progress = p }) callback@ { result ->
            exportCancellation = null
            if (isDestroyed) return@callback
            dialog.dismiss()
            result.onSuccess { startActivity(MediaReviewActivity.intent(this, output)) }.onFailure {
                Toast.makeText(this, it.message ?: "Export failed", Toast.LENGTH_LONG).show()
            }
        }
    }
}
