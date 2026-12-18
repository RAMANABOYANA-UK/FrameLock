package com.framelock.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.widget.*
import com.framelock.core.model.TakeReview

internal fun Activity.reviewDialog(
    review: TakeReview,
    retake: () -> Unit,
    keep: () -> Unit
): AlertDialog {
    val rows = reviewRows(review)
    val body = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val inset = (18 * resources.displayMetrics.density).toInt()
        setPadding(inset, inset, inset, inset)
    }
    fun line(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) {
        body.addView(TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, if (bold) 20 else 6, 0, 4)
        })
    }
    fun check(row: ReviewRow) {
        line("${row.title} · ${row.label}", 15f, verdictColor(row.verdict), true)
        line(row.reason, 14f)
    }
    line(review.summaryHeadline, 19f, bold = true)
    line("Score  ${review.totalScore}/100", 23f, bold = true)
    line("Poses only · No video captured", 13f, Color.LTGRAY)
    rows.scored.forEach(::check)
    line("Advisory · 0 points", 18f, bold = true)
    if (rows.advisory.isEmpty()) line("No additional checks for this shot.", 14f)
    rows.advisory.forEach(::check)
    line("Line crossings", 18f, bold = true)
    if (rows.crossings.isEmpty()) line("No crossings logged.", 14f)
    rows.crossings.forEach { line(it, 14f) }
    if (review.intentionalCross) line("Kept as intentional", 15f, bold = true)
    return AlertDialog.Builder(this)
        .setTitle(review.shotTitle)
        .setView(ScrollView(this).apply { addView(body) })
        .setNegativeButton("Retake") { _, _ -> retake() }
        .apply {
            if (!review.intentionalCross && rows.crossings.isNotEmpty())
                setPositiveButton("Keep as intentional") { _, _ -> keep() }
        }
        .setOnCancelListener { retake() }
        .create()
}
