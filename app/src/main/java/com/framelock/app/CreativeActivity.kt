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
        setTextColor(if (selected) FrameLockStyle.white else FrameLockStyle.muted)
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
        screen("Your creative companion", "What are we creating today?", "Start with the camera, or choose a goal to get a little guidance.")
        card("Quick Camera", "Open the camera and start right away", "static") { camera() }
        data class Goal(val name: String, val description: String, val category: ShotCategory?, val illustration: String)
        val goals = listOf(
            Goal("Cinematic Video", "Learn camera movement", ShotCategory.MOVEMENT, "pan"),
            Goal("Short Film", "Plan a conversation or scene", ShotCategory.FRAMING, "two_shot"),
            Goal("Portrait", "Choose a flattering view", ShotCategory.SIZE, "close_up"),
            Goal("Product Video", "Show shape and detail", ShotCategory.COMPOSITION, "insert"),
            Goal("Travel Film", "Set the scene around you", ShotCategory.FRAMING, "wide"),
            Goal("Frame Memory", "Revisit a saved composition", null, "static")
        )
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(grid)
        goals.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            grid.addView(row, LinearLayout.LayoutParams(-1, -2))
            pair.forEach { goal ->
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = FrameLockStyle.rounded(FrameLockStyle.surface, 18f)
                    setPadding(dp(14), dp(16), dp(14), dp(16))
                    isClickable = true; isFocusable = true
                    setOnClickListener { if (goal.category == null) camera(recreate = true) else catalog(goal.category) }
                    addView(ShotIllustrationView(this@CreativeActivity, goal.illustration), LinearLayout.LayoutParams(-1, dp(52)))
                    addView(styledText(this@CreativeActivity, goal.name, 16f, FrameLockStyle.white, true).apply { setPadding(0, dp(3), 0, 0) })
                    addView(styledText(this@CreativeActivity, goal.description, 12f, FrameLockStyle.muted).apply { setPadding(0, dp(3), 0, 0) })
                }
                row.addView(tile, LinearLayout.LayoutParams(0, dp(148), 1f).apply { setMargins(dp(3), dp(8), dp(3), dp(3)) })
            }
            if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, dp(148), 1f))
        }
        val recent = prefs.getString("lastShot", null)?.let { id -> library.find { it.id == id } }
        if (recent != null) {
            text("RECENTLY USED", 11f, FrameLockStyle.blue, true, 18)
            card(recent.name, friendlyDescription(recent), recent.id) { coach(recent) }
        }
        text("RECOMMENDED TO TRY", 11f, FrameLockStyle.blue, true, 18)
        val recommended = listOf("static", "pan", "close_up").mapNotNull { id -> library.find { it.id == id } }
        recommended.forEach { shot ->
            card(shot.name, "${friendlyDescription(shot)}  ·  ${shotDifficulty(shot)}", shot.id) { coach(shot) }
        }
        action("Cinematic projects", true) { startActivity(Intent(this, com.framelock.app.capture.FilmProjectActivity::class.java)) }
        action("Browse all shots", true) { catalog() }
        action("Shot Coach Studio") { startActivity(Intent(this, StudioActivity::class.java)) }
        action("Conversation practice") { startActivity(Intent(this, ArActivity::class.java)) }
        action("Settings · ${experience().name.lowercase().replaceFirstChar(Char::uppercase)}") { settings() }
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
        var selected = initial
        var query = ""
        var difficulty = "All levels"
        var guidance = "Any guidance"
        fun render() {
            screen("Shot library", "Find a shot", "Start simple. Live guidance is available only when phone sensors can check it.")
            val search = EditText(this).apply {
                hint = "Search shots"
                setSingleLine(true)
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                setTextColor(FrameLockStyle.white); setHintTextColor(FrameLockStyle.muted)
                background = FrameLockStyle.rounded(FrameLockStyle.surface, 14f)
                setPadding(dp(14), 0, dp(14), 0)
                setText(query)
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { query = s?.toString().orEmpty() }
                    override fun afterTextChanged(s: Editable?) = Unit
                })
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_SEARCH) { render(); true } else false
                }
            }
            root.addView(search, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(12) })
            val categories = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(categories) }, LinearLayout.LayoutParams(-1, dp(58)))
            val options = listOf(null) + ShotCategory.entries
            options.forEach { category ->
                val label = category?.let(::categoryName) ?: "All"
                categories.addView(pill(label, selected == category) { selected = category; render() }, LinearLayout.LayoutParams(-2, dp(44)).apply { setMargins(0, 0, dp(6), 0) })
            }
            val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            root.addView(filters)
            filters.addView(pill(difficulty) { difficulty = when (difficulty) {
                "All levels" -> "Beginner"; "Beginner" -> "Creator"; "Creator" -> "Advanced"; else -> "All levels"
            }; render() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(4), 0) })
            filters.addView(pill(guidance) { guidance = when (guidance) { "Any guidance" -> "Live guided"; "Live guided" -> "Guided practice"; "Guided practice" -> "Learn only"; else -> "Any guidance" }; render() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(4), 0, 0, 0) })
            val recentId = prefs.getString("lastShot", null)
            val items = filterShots(library, query, selected, difficulty, guidance).sortedWith(
                compareByDescending<ShotType> { it.id == recentId }.thenBy { shotDifficulty(it) != "Beginner" }.thenBy { it.name }
            )
            text("${items.size} shots", 13f, FrameLockStyle.muted, top = 12)
            val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            root.addView(rows)
            items.chunked(2).forEach { pair ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                rows.addView(row)
                pair.forEach { shot ->
                    val tile = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = FrameLockStyle.rounded(FrameLockStyle.surface, 16f)
                        setPadding(dp(9), dp(9), dp(9), dp(10))
                        isClickable = true; isFocusable = true
                        contentDescription = "${shot.name}. ${friendlyDescription(shot)}. ${guidanceLabel(shot)}. ${shotDifficulty(shot)}."
                        setOnClickListener { coach(shot) }
                        addView(ShotIllustrationView(this@CreativeActivity, shot.id), LinearLayout.LayoutParams(-1, dp(96)))
                        addView(styledText(this@CreativeActivity, shot.name, 15f, FrameLockStyle.white, true).apply { setPadding(0, dp(5), 0, 0); maxLines = 1 })
                        addView(styledText(this@CreativeActivity, friendlyDescription(shot), 12f, FrameLockStyle.muted).apply { setPadding(0, dp(3), 0, 0); maxLines = 2 })
                        addView(styledText(this@CreativeActivity, "${shotDifficulty(shot)} · ${guidanceLabel(shot)}", 10f, FrameLockStyle.blue).apply { setPadding(0, dp(5), 0, 0); maxLines = 1 })
                    }
                    row.addView(tile, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(5), dp(3), dp(5)) })
                }
                if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            }
            if (items.isEmpty()) text("No shots match those choices. Try a shorter search or another filter.", 14f, FrameLockStyle.muted)
            action("Home") { home() }
        }
        render()
    }

    private fun coach(shot: ShotType) {
        prefs.edit().putString("lastShot", shot.id).apply()
        val recipe = recipe(shot)
        screen("Shot guide · ${shotDifficulty(shot)}", shot.name, friendlyDescription(shot))
        root.addView(ShotIllustrationView(this, shot.id), LinearLayout.LayoutParams(-1, dp(210)).apply { topMargin = dp(14) })
        text("WHY TRY IT", 11f, FrameLockStyle.blue, true, 14)
        text(recipe.purpose, 15f, FrameLockStyle.white)
        text("WHEN TO USE IT", 11f, FrameLockStyle.blue, true, 14)
        text(whenToUse(shot), 15f, FrameLockStyle.white)
        text("HOW TO SHOOT IT", 11f, FrameLockStyle.blue, true, 14)
        val steps = shot.howToShoot.take(3)
        steps.forEachIndexed { index, step ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = FrameLockStyle.rounded(FrameLockStyle.surface, 14f)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                addView(styledText(this@CreativeActivity, "${index + 1}", 16f, FrameLockStyle.blue, true), LinearLayout.LayoutParams(dp(30), -1))
                addView(styledText(this@CreativeActivity, step, 14f, FrameLockStyle.white))
            }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        }
        text("${guidanceLabel(shot)}  ·  ${shotDifficulty(shot)}", 13f, FrameLockStyle.blue, true, 12)
        text(when (shot.guidanceLevel) {
            GuidanceLevel.LIVE -> "Phone movement guidance is available for this shot."
            GuidanceLevel.FRAMING_GUIDE -> "Use the visual guide while you compose the frame."
            GuidanceLevel.REFERENCE -> "Your phone cannot measure this technique."
        }, 13f, FrameLockStyle.muted)
        if (shot.guidanceLevel == GuidanceLevel.REFERENCE) text("Your phone cannot check this technique. Use these steps as a reference.", 13f, FrameLockStyle.muted)
        action("Try this shot", true) { camera(shot.id) }
        if (shot.guidanceLevel == GuidanceLevel.LIVE) action("Practice with live camera guidance") {
            startActivity(Intent(this, ArActivity::class.java).putExtra("practiceShot", shot.id))
        }
        action("Learn more") { technicalDetails(shot) }
        action("Back to shots") { catalog(shot.category) }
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
