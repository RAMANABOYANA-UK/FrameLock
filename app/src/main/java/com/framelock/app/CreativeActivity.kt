package com.framelock.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import com.framelock.app.capture.CaptureActivity
import com.framelock.app.capture.cameraRoot
import com.framelock.core.model.*

/** Main discovery and coaching flow. Camera engines stay in CaptureActivity. */
class CreativeActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("creative", 0) }
    private lateinit var root: LinearLayout
    private lateinit var library: List<ShotType>

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        FrameLockStyle.init(this)
        library = AssetShotLibrary.load(assets)
        if (prefs.getBoolean("welcomed", false)) home() else welcome(0)
    }

    private fun screen(eyebrow: String, title: String, subtitle: String? = null) {
        val outer = cameraRoot()
        outer.setBackgroundColor(FrameLockStyle.background)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(28))
        }
        outer.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        scroll.addView(root)
        text(eyebrow.uppercase(), 11f, FrameLockStyle.blue, true, top = 8)
        text(title, 29f, FrameLockStyle.white, true, top = 6)
        if (!subtitle.isNullOrBlank()) text(subtitle, 15f, FrameLockStyle.muted, top = 4)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float = 16f, color: Int = FrameLockStyle.white,
                     bold: Boolean = false, top: Int = 8): TextView = styledText(this, value, size, color, bold).also {
        it.setPadding(dp(2), dp(top), dp(2), dp(5))
        root.addView(it, LinearLayout.LayoutParams(-1, -2))
    }

    private fun pill(label: String, selected: Boolean = false, click: () -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(if (selected) FrameLockStyle.background else FrameLockStyle.white)
        background = FrameLockStyle.rounded(if (selected) FrameLockStyle.blue else FrameLockStyle.raised, 18f)
        minHeight = dp(48)
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { click() }
    }

    private fun action(label: String, primary: Boolean = false, click: () -> Unit) {
        val b = pill(label, primary, click)
        val lp = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }
        root.addView(b, lp)
    }

    private fun card(title: String, subtitle: String, shotId: String? = null, click: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = FrameLockStyle.rounded(FrameLockStyle.surface, 18f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
        }
        if (shotId != null) box.addView(ShotIllustrationView(this, shotId), LinearLayout.LayoutParams(-1, dp(106)))
        box.addView(styledText(this, title, 16f, FrameLockStyle.white, true).apply { setPadding(0, dp(8), 0, 0) })
        box.addView(styledText(this, subtitle, 12f, FrameLockStyle.muted).apply { setPadding(0, dp(3), 0, 0); maxLines = 2 })
        root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    private fun welcome(page: Int) {
        val titles = listOf("Make the shot you imagined", "Know where to start", "Keep the moments that matter")
        val body = listOf(
            "Create photos and videos with simple, practical camera guidance.",
            "Pick a shot and follow one clear step at a time. Guidance only appears when your phone can support it.",
            "Save your work on this phone and use a saved frame to help recreate a composition."
        )
        screen("FrameLock", titles[page], body[page])
        root.addView(ShotIllustrationView(this, listOf("static", "pan", "arc")[page]), LinearLayout.LayoutParams(-1, dp(230)).apply { topMargin = dp(20) })
        action(if (page == 2) "Get started" else "Continue", true) {
            if (page == 2) finishWelcome() else welcome(page + 1)
        }
        action("Skip introduction") { finishWelcome() }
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
                    onStudio = { startActivity(Intent(this@CreativeActivity, StudioActivity::class.java)) },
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
        screen("Preferences", "Choose your detail level", "All levels use the same evidence. Pro shows more camera details.")
        Experience.entries.forEach { level -> action(level.name.lowercase().replaceFirstChar(Char::uppercase), experience() == level) {
            prefs.edit().putString("level", level.name).apply(); home()
        } }
        if (experience() == Experience.PRO) action("Camera diagnostics") {
            val report = com.framelock.app.capture.CameraDiagnostics.report()
            android.app.AlertDialog.Builder(this).setTitle("Camera diagnostics").setMessage(report)
                .setPositiveButton("Close", null).setNeutralButton("Share report") { _, _ ->
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, report), "Share camera diagnostics"))
                }.show()
        }
        action("Show introduction") { welcome(0) }
        action("Back") { home() }
    }

    private fun categoryName(category: ShotCategory) = when (category) {
        ShotCategory.SIZE -> "Shot size"; ShotCategory.ANGLE -> "Camera angle"; ShotCategory.FRAMING -> "Framing"
        ShotCategory.MOVEMENT -> "Movement"; ShotCategory.COMPOSITION -> "Composition"; ShotCategory.SPECIAL -> "Special techniques"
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
        android.app.AlertDialog.Builder(this)
            .setTitle("About ${shot.name}")
            .setMessage("${shot.description}\n\nGuidance: ${guidanceLabel(shot)}\n\n${shot.howToShoot.joinToString("\n") { "•  $it" }}")
            .setPositiveButton("Done", null).show()
    }

    private fun camera(shot: String? = null, recreate: Boolean = false) {
        prefs.edit().putString("lastShot", shot).apply()
        startActivity(Intent(this, CaptureActivity::class.java).putExtra("coachShot", shot).putExtra("recreate", recreate))
    }
}
