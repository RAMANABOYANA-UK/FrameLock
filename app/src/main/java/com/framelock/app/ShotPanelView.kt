package com.framelock.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.widget.*
import com.framelock.core.model.*

internal class ShotPanelView(context: Context, select: (Int) -> Unit) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val title = TextView(context).apply {
        textSize = 15f
        setTextColor(Color.WHITE)
        setTypeface(null, Typeface.BOLD)
    }
    private val badge = TextView(context).apply {
        textSize = 12f
        setTextColor(Color.WHITE)
        setBackgroundColor(0xFF344558.toInt())
        setPadding(16, 6, 16, 6)
    }
    private val previous = button("Previous") { select(-1) }
    private val next = button("Next") { select(1) }
    private var type: ShotType? = null
    private val guide = button("How to shoot") {
        type?.let { entry ->
            val steps = entry.howToShoot.mapIndexed { index, step -> "${index + 1}. $step" }
            AlertDialog.Builder(context).setTitle(entry.name)
                .setMessage(entry.description + "\n\n" + steps.joinToString("\n\n"))
                .setPositiveButton("Close", null).show()
        }
    }
    private val checks = TextView(context).apply {
        textSize = 13f
        setTextColor(Color.WHITE)
        setPadding(16, 4, 16, 8)
    }
    private val scroll = ScrollView(context).apply { addView(checks) }
    private var nextDraw = 0L
    private var latest = emptyList<RuleResult>()
    private val render = Runnable {
        nextDraw = SystemClock.elapsedRealtime() + 200L
        val text = SpannableStringBuilder()
        latest.forEach { result ->
            if (text.isNotEmpty()) text.append('\n')
            text.append("${ruleName(result.ruleId)} · ${result.verdict}  ",
                ForegroundColorSpan(verdictColor(result.verdict)), 0)
            text.append(result.reason)
        }
        checks.text = text
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(0xD0161D25.toInt())
        setPadding((10 * dp).toInt(), 4, (10 * dp).toInt(), 4)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LayoutParams(0, -2, 1f))
            addView(badge)
        })
        addView(LinearLayout(context).apply {
            addView(previous, LayoutParams(0, -2, 1f))
            addView(guide, LayoutParams(0, -2, 1.4f))
            addView(next, LayoutParams(0, -2, 1f))
        })
        addView(scroll, LayoutParams(-1, (80 * dp).toInt()))
    }

    private fun button(label: String, click: () -> Unit) = Button(context).apply {
        isAllCaps = false
        text = label
        textSize = 13f
        setOnClickListener { click() }
    }

    fun bind(shot: ShotPlan, entry: ShotType?) {
        type = entry
        title.text = shot.title
        guide.isEnabled = entry != null
        badge.text = when (entry?.guidanceLevel) {
            GuidanceLevel.LIVE -> "Live"
            GuidanceLevel.FRAMING_GUIDE -> "Guide"
            GuidanceLevel.REFERENCE -> "Reference"
            null -> "Unavailable"
        }
        scroll.visibility = if (entry?.guidanceLevel == GuidanceLevel.LIVE) VISIBLE else GONE
        clearChecks()
    }

    fun buttons(state: TakeButtons) {
        previous.isEnabled = state.previous
        next.isEnabled = state.next
    }

    fun clearChecks() {
        removeCallbacks(render)
        nextDraw = 0L
        checks.setTextColor(verdictColor(RuleVerdict.UNVERIFIED))
        checks.text = "UNVERIFIED · Waiting for a pose"
        scroll.scrollTo(0, 0)
    }

    fun submit(results: List<RuleResult>) {
        latest = results
        removeCallbacks(render)
        val wait = nextDraw - SystemClock.elapsedRealtime()
        if (wait <= 0) render.run() else postDelayed(render, wait)
    }
}
