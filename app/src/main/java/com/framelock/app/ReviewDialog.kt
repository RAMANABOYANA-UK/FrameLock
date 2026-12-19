package com.framelock.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import com.framelock.app.ui.*
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.compose.ui.platform.ComposeView
import com.framelock.core.model.TakeReview

internal fun ComponentActivity.reviewDialog(
    review: TakeReview,
    timeline: TakeTimeline = ShootingSession.timeline,
    retake: () -> Unit,
    keep: () -> TakeReview?
): ComponentDialog {
    val dialog = ComponentDialog(this, android.R.style.Theme_Material_NoActionBar)
    dialog.setOnCancelListener { retake() }
    dialog.setContentView(ComposeView(this).apply {
        setContent {
            var rows by remember { mutableStateOf(sensorReviewRows(review, timeline.origin)) }
            var error by remember { mutableStateOf(false) }
            val close = { dialog.dismiss(); retake() }
            Workspace(review.shotTitle, close, footer = { Action(rows.retakeAction, Glyph.Retry, onClick = close) }) {
                Pane(rows.headline) {
                    rows.scoreLine?.let { Body(it, Paper) }
                    Body("Motion data only · No video captured")
                    Body(timeline.summary)
                }
                listOf("Published checks" to rows.scored, "Advisory · Outside score" to rows.advisory).forEach { (name, checks) ->
                    Pane(name) {
                        if (checks.isEmpty()) Body("No checks for this shot.")
                        checks.forEach {
                            Label("${it.title} · ${it.label} ${it.points}", androidx.compose.ui.graphics.Color(verdictColor(it.verdict)))
                            Body(it.reason)
                        }
                    }
                }
                Pane("Line crossings") {
                    if (rows.eventLabels.isEmpty()) Body("No crossings logged.")
                    rows.eventLabels.forEach { Body(it) }
                    if (timeline.events.isNotEmpty()) Label("Live transitions", Lime)
                    timeline.events.forEach { Body(it) }
                }
                if (error) Body("Take unavailable", Coral)
                if (rows.canKeep) Action("Keep as intentional", Glyph.Check, false) {
                    val kept = keep()
                    if (kept == null) error = true else rows = sensorReviewRows(kept, timeline.origin)
                }
            }
        }
    })
    return dialog
}
