package com.framelock.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.widget.*
import com.framelock.core.model.TakeReview

internal fun Activity.reviewDialog(
    review: TakeReview,
    timeline: TakeTimeline = ShootingSession.timeline,
    retake: () -> Unit,
    keep: () -> TakeReview?
): AlertDialog {
    val inset = (16 * resources.displayMetrics.density).toInt()
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(inset, inset, inset, inset)
        setBackgroundColor(FrameLockStyle.background)
    }
    val scroll = ScrollView(this).apply { addView(body) }
    fun LinearLayout.line(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) {
        addView(TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, if (bold) 20 else 6, 0, 4)
        })
    }
    fun LinearLayout.checkRow(row: ReviewRow) {
        line("${row.title} · ${row.label}  ${row.points}", 15f, verdictColor(row.verdict), true)
        line(row.reason, 14f)
    }
    fun render(rows: ReviewRows) {
        body.removeAllViews()
        body.line(rows.headline, 19f, bold = true)
        rows.scoreLine?.let { body.line(it, 22f, bold = true) }
        body.line("Motion data only · No video captured", 13f, Color.LTGRAY)
        body.line(timeline.summary, 14f)
        rows.scored.forEach { body.checkRow(it) }
        val advisory = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = FrameLockStyle.rounded(FrameLockStyle.surface, 18f)
            setPadding(inset, 0, inset, inset)
            line("Advisory checks (not in score)", 16f, bold = true)
            if (rows.advisory.isEmpty()) line("No additional checks for this shot.", 14f)
            rows.advisory.forEach { checkRow(it) }
        }
        body.addView(advisory, LinearLayout.LayoutParams(-1, -2).apply { topMargin = inset })
        body.line("Line crossings", 18f, bold = true)
        if (rows.eventLabels.isEmpty()) body.line("No crossings logged.", 14f)
        rows.eventLabels.forEach { body.line(it, 14f) }
        if (timeline.events.isNotEmpty()) {
            body.line("Live transitions", 16f, bold = true)
            body.line(timeline.events.joinToString("\n"), 14f)
        }
        scroll.scrollTo(0, 0)
    }
    val rows = sensorReviewRows(review, timeline.origin)
    render(rows)
    val dialog = AlertDialog.Builder(this)
        .setTitle(review.shotTitle)
        .setView(scroll)
        .setNegativeButton(rows.retakeAction) { _, _ -> retake() }
        .apply { if (rows.canKeep) setPositiveButton("Keep as intentional", null) }
        .setOnCancelListener { retake() }
        .create()
    if (rows.canKeep) dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
            val updated = keep()
            if (updated != null) {
                render(sensorReviewRows(updated, timeline.origin))
                button.visibility = View.GONE
            } else Toast.makeText(this, "Take unavailable", Toast.LENGTH_SHORT).show()
        }
    }
    return dialog
}
