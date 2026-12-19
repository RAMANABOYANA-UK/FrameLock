package com.framelock.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Gravity
import android.widget.*
import com.framelock.core.model.RuleResult
import com.framelock.core.model.RuleVerdict

internal class ShotPanelView(context: Context, select: (Int) -> Unit) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private fun label(size: Float, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(null, Typeface.BOLD)
    }
    private val title = label(15f, true)
    private val description = label(13f)
    private val darkWarning = label(13f, true).apply {
        text = "Light · too dark for stable tracking"
        setTextColor(LineWarning.AMBER.color)
        visibility = GONE
    }
    private val badge = label(12f, true).apply {
        setTextColor(Color.BLACK)
        setPadding(16, 6, 16, 6)
    }
    private val steps = label(13f)
    private val previous = button("Previous") { select(-1) }
    private val next = button("Next") { select(1) }
    private val guide = button("How to shoot") { expand(steps.visibility != VISIBLE) }
    private val rows = LinearLayout(context).apply { orientation = VERTICAL }
    private val scroll = ScrollView(context).apply {
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(steps)
            addView(rows)
        })
    }
    private lateinit var model: ShotPanelModel
    private val gate = RefreshGate()
    private var pending = false
    private var waiting = false
    private var latest = emptyList<RuleResult>()
    private val render = Runnable {
        pending = false
        gate.rendered(SystemClock.elapsedRealtime())
        badge.setBackgroundColor(model.badgeColor(latest.any { it.verdict != RuleVerdict.UNVERIFIED }))
        rows.removeAllViews()
        // The shake row contains the measured RMS in rad/s, or an explicit "Not verified".
        if (context.experience() != Experience.PRO) { rows.addView(label(15f).apply { text = guidance(latest, "Follow the shot instructions.") }); return@Runnable }
        for (result in latest.sortedByDescending { it.ruleId == "shake" }) {
            val row = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 4, 0, 4)
            }
            row.addView(label(11f, true).apply {
                text = if (result.verdict == RuleVerdict.UNVERIFIED) "? UNVERIFIED" else result.verdict.name
                setTextColor(Color.BLACK)
                setBackgroundColor(verdictColor(result.verdict))
                setPadding(8, 4, 8, 4)
            })
            row.addView(label(12f).apply {
                text = "${ruleName(result.ruleId)} · ${result.reason}"
                setPadding(12, 0, 0, 0)
            }, LayoutParams(0, -2, 1f))
            rows.addView(row)
        }
    }

    init {
        orientation = VERTICAL
        background = FrameLockStyle.rounded(0xe61c2224.toInt(), 22f)
        setPadding((10 * dp).toInt(), 4, (10 * dp).toInt(), 4)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LayoutParams(0, -2, 1f))
            addView(badge)
        })
        addView(darkWarning)
        addView(description)
        addView(LinearLayout(context).apply {
            addView(previous, LayoutParams(0, -2, 1f))
            addView(guide, LayoutParams(0, -2, 1.4f))
            addView(next, LayoutParams(0, -2, 1f))
        })
        addView(scroll)
    }

    private fun button(label: String, click: () -> Unit) = Button(context).apply {
        isAllCaps = false
        text = label
        textSize = 13f
        setOnClickListener { click() }
    }

    private fun expand(expanded: Boolean) {
        steps.visibility = if (expanded) VISIBLE else GONE
        guide.text = if (expanded) "Hide steps" else "How to shoot"
        scroll.layoutParams = LayoutParams(-1, ((if (expanded) 132 else if (model.live) 76 else 42) * dp).toInt())
        scroll.scrollTo(0, 0)
    }

    fun bind(value: ShotPanelModel) {
        model = value
        title.text = value.title
        description.text = value.description
        steps.text = value.steps
        guide.isEnabled = value.steps.isNotEmpty()
        badge.text = value.badge
        expand(false)
        waiting = false
        clearChecks()
    }

    fun showLight(light: AmbientLight) {
        darkWarning.visibility = if (light == AmbientLight.DARK) VISIBLE else GONE
    }

    fun buttons(state: TakeButtons) {
        previous.isEnabled = state.previous
        next.isEnabled = state.next
    }

    fun clearChecks() {
        if (!::model.isInitialized || waiting) return
        removeCallbacks(render)
        pending = false
        waiting = true
        badge.setBackgroundColor(model.badgeColor(false))
        rows.removeAllViews()
        rows.addView(label(13f).apply {
            text = if (model.live) WAITING else GUIDE_ONLY
            setTextColor(LineWarning.GREY.color)
        })
    }

    fun submit(results: List<RuleResult>) {
        waiting = false
        latest = results
        if (pending) return
        val wait = gate.delayMs(SystemClock.elapsedRealtime())
        if (wait == 0L) render.run() else {
            pending = true
            postDelayed(render, wait)
        }
    }
}

