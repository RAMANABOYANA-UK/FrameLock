package com.framelock.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import com.framelock.app.capture.CaptureActivity
import com.framelock.app.ui.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import com.framelock.core.model.*

/** Main discovery and coaching flow. Camera engines stay in CaptureActivity. */
class CreativeActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("creative", 0) }

    private lateinit var library: List<ShotType>

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        FrameLockStyle.init(this)
        library = AssetShotLibrary.load(assets)
        if (prefs.getBoolean("welcomed", false)) home() else welcome(0)
    }

    private fun welcome(page: Int) {
        val titles = listOf("Make the shot you imagined", "Know where to start", "Keep the moments that matter")
        val body = listOf(
            "Create photos and videos with simple, practical camera guidance.",
            "Pick a shot and follow one clear step at a time. Guidance only appears when your phone can support it.",
            "Save your work on this phone and use a saved frame to help recreate a composition."
        )
        setContentView(androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                com.framelock.app.ui.CreativeWelcome(page, titles[page], body[page],
                    { if (page == 2) finishWelcome() else welcome(page + 1) }, ::finishWelcome)
            }
        })
    }
    private fun finishWelcome() { prefs.edit().putBoolean("welcomed", true).apply(); home() }

    private fun home() {
        val recent = prefs.getString("lastShot", null)?.let { id -> library.find { it.id == id } }
        val goals = listOf(
            Triple("Cinematic video", "Camera movement") { catalog(ShotCategory.MOVEMENT) },
            Triple("Short film", "Storytelling and framing") { catalog(ShotCategory.FRAMING) },
            Triple("Portrait", "Frame a person") { catalog(ShotCategory.SIZE) },
            Triple("Product video", "Shape and detail") { catalog(ShotCategory.COMPOSITION) },
            Triple("Travel film", "Establish a location") { catalog(ShotCategory.FRAMING) }
        )
        val view = androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                com.framelock.app.ui.CreativeHome(
                    onCamera = { camera() },
                    onBack = { finish() }, onGallery = { startActivity(com.framelock.app.capture.MediaReviewActivity.intent(this@CreativeActivity, null)) },
                    onProjects = { startActivity(Intent(this@CreativeActivity, com.framelock.app.capture.FilmProjectActivity::class.java)) },
                    onLibrary = { catalog() },
                    onMemory = { camera(recreate = true) },
                    onSettings = { settings() },
                    onDialogue = { startActivity(Intent(this@CreativeActivity, ArActivity::class.java)) },
                    onRecent = recent?.let { shot -> { coach(shot) } },
                    goals = goals
                )
            }
        }
        setContentView(view)
    }
    private fun settings() {
        setContentView(androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                com.framelock.app.ui.CreativeSettings(experience(), ::home, { level ->
                    prefs.edit().putString("level", level.name).apply()
                    settings()
                }, ::diagnostics, { welcome(0) })
            }
        })
    }

    private fun diagnostics() {
        val report = com.framelock.app.capture.CameraDiagnostics.report()
        setContent {
            BackHandler { settings() }
            Workspace("Camera diagnostics", ::settings) {
                Pane("Device report") {
                    Body(report)
                    Action("Share report", Glyph.Next) {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, report), "Share camera diagnostics"))
                    }
                }
            }
        }
    }
    private fun catalog(initial: ShotCategory? = null) {
        val recent = prefs.getString("lastShot", null)
        setContentView(androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                com.framelock.app.ui.CreativeLibrary(library, initial, recent, ::home, ::coach)
            }
        })
    }

    private fun coach(shot: ShotType) {
        prefs.edit().putString("lastShot", shot.id).apply()
        setContentView(androidx.compose.ui.platform.ComposeView(this).apply {
            setContent {
                com.framelock.app.ui.CreativeGuide(shot, { catalog(shot.category) }, { camera(shot.id) },
                    { startActivity(Intent(this@CreativeActivity, ArActivity::class.java).putExtra("practiceShot", shot.id)) },
                    { technicalDetails(shot) })
            }
        })
    }
    private fun technicalDetails(shot: ShotType) {
        setContent {
            BackHandler { coach(shot) }
            Workspace(shot.name, { coach(shot) }) {
                Pane(guidanceLabel(shot)) {
                    Body(shot.description, Paper)
                    shot.howToShoot.forEachIndexed { i, instruction ->
                        Label("Step ${i + 1}", Lime)
                        Body(instruction)
                    }
                    Action("Try this shot", Glyph.Camera) { camera(shot.id) }
                }
            }
        }
    }
    private fun camera(shot: String? = null, recreate: Boolean = false) {
        if (shot != null) prefs.edit().putString("lastShot", shot).apply()
        startActivity(Intent(this, CaptureActivity::class.java).putExtra("coachShot", shot).putExtra("recreate", recreate))
    }
}
