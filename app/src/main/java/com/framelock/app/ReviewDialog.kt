package com.framelock.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.widget.*
import com.framelock.core.model.TakeReview
import com.framelock.core.model.RuleVerdict

internal fun Activity.reviewDialog(
    review: TakeReview,
    retake: () -> Unit,
    keep: () -> TakeReview?
): AlertDialog {
    val inset = (16 * resources.displayMetrics.density).toInt()
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(inset, inset, inset, inset)
        setBackgroundColor(0xFF10151C.toInt())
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
    fun render(current: TakeReview, rows: ReviewRows) {
        body.removeAllViews()
        body.line(current.summaryHeadline, 19f, bold = true)
        body.line("Score  ${current.totalScore}/100  ·  ${rows.recommendation}", 22f, bold = true)
        body.line("Motion data only · No video captured", 13f, Color.LTGRAY)
        if (rows.scored.all { it.verdict == RuleVerdict.UNVERIFIED }) {
            body.line("No measured score checks. Advisory results do not affect the score.", 14f, Color.LTGRAY)
        }
        rows.scored.forEach { body.checkRow(it) }
        val advisory = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF263140.toInt())
            setPadding(inset, 0, inset, inset)
            line("Advisory checks (not in score)", 16f, bold = true)
            if (rows.advisory.isEmpty()) line("No additional checks for this shot.", 14f)
            rows.advisory.forEach { checkRow(it) }
        }
        body.addView(advisory, LinearLayout.LayoutParams(-1, -2).apply { topMargin = inset })
        body.line("Line crossings", 18f, bold = true)
        if (rows.eventLabels.isEmpty()) body.line("No crossings logged.", 14f)
        rows.eventLabels.forEach { body.line(it, 14f) }
        scroll.scrollTo(0, 0)
    }
    val rows = reviewRows(review)
    render(review, rows)
    val dialog = AlertDialog.Builder(this)
        .setTitle(review.shotTitle)
        .setView(scroll)
        .setNegativeButton("Retake") { _, _ -> retake() }
        .apply { if (rows.canKeep) setPositiveButton("Keep as intentional", null) }
        .setOnCancelListener { retake() }
        .create()
    if (rows.canKeep) dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { button ->
            val updated = keep()
            if (updated != null) {
                render(updated, reviewRows(updated))
                button.visibility = View.GONE
            } else Toast.makeText(this, "Take unavailable", Toast.LENGTH_SHORT).show()
        }
    }
    return dialog
}
