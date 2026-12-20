package com.framelock.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.Take
import com.framelock.core.model.CheckOutcome
import com.framelock.core.model.TakeReview
import com.framelock.core.model.TrackingState

internal fun TakeReview.scoreText() =
    if (lineCheck.inconclusive && eyelineCheck.inconclusive && framingCheck.inconclusive) "—"
    else totalScore.toString()

internal fun TakeReview.verdict() = when {
    lineCheck.inconclusive -> "Tracking incomplete"
    !lineCheck.passed -> "Line crossed"
    !eyelineCheck.passed && !eyelineCheck.inconclusive -> "Eyeline mismatch"
    !framingCheck.passed && !framingCheck.inconclusive -> "Check framing"
    intentionalCross && crossingEvents.isNotEmpty() -> "Intentional cross"
    eyelineCheck.inconclusive || framingCheck.inconclusive -> "Line verified"
    else -> "Good take"
}

internal fun TakeReview.tone() = when {
    lineCheck.inconclusive -> Color(0xFFFFCD61)
    recommendRetake -> Coral
    else -> Mint
}

@Composable
internal fun Review(take: Take, archived: Boolean = false, onCapture: (() -> Unit)? = null, latest: Boolean, busy: Boolean, onBack: () -> Unit,
                    onLive: () -> Unit, onKeep: () -> Unit, onRetake: (corrected: Boolean) -> Unit) {
    val review = take.review
    val crossed = review.crossingEvents.isNotEmpty() && !review.intentionalCross
    Page("Take review", "${if (take.rehearsal) "Demo" else "AR"}   /   Shot ${two(review.shotNumber)}   /   Take ${two(take.number)}", onBack) {
        Summary(review)
        if (take.rehearsal && !crossed && review.lineCheck.passed) {
            Body("The camera stayed on one side. The actors will keep their places on screen when you cut between shots.", Paper)
            Action("Practise with AR", Glyph.Camera, enabled = !busy, onClick = onLive)
        }
        if (!archived && onCapture != null) Action("Shoot this shot", Glyph.Camera, enabled = !busy, onClick = onCapture)
        if (crossed) {
            Body(if (take.rehearsal) "The camera crossed the line between the actors. They would appear to swap seats. Watch how turning back fixes it."
                else "Return to the original side of the actors to preserve their screen direction.")
        }
        if (archived) {
            Body("Saved practice · Camera path only")
        } else if (take.rehearsal && crossed) {
            Action("Watch the fix", Glyph.Play, enabled = !busy) { onRetake(true) }
        } else {
            Action(if (review.recommendRetake) "Set up retake" else "Back to shots", primary = !take.rehearsal || !review.lineCheck.passed,
                icon = Glyph.Mark, enabled = !busy) { onRetake(false) }
        }
        Timeline(take)
        if (latest && crossed) {
            Action("Keep as intentional", Glyph.Check, primary = false, enabled = !busy, onClick = onKeep)
        }
        Spacer(Modifier.height(1.dp))
        Label("Score breakdown")
        Column(Modifier.fillMaxWidth().glass(dense = true)) {
            CheckRow("180° line", review.lineCheck)
            Divider()
            CheckRow("Eyeline", review.eyelineCheck)
            Divider()
            CheckRow("Framing", review.framingCheck)
        }
        if (review.extraChecks.isNotEmpty()) {
            Label("Additional guidance")
            Column(Modifier.fillMaxWidth().glass(dense = true)) {
                review.extraChecks.forEachIndexed { i, check ->
                    if (i != 0) Divider()
                    CheckRow(check.checkName.replace('_', ' ').replaceFirstChar { it.uppercase() }, check)
                }
            }
        }
        Body(if (take.framesChecked > 0) "Checked ${take.framesChecked} frames on this device. Head direction estimates eyeline. Frames with multiple faces are excluded."
            else "Camera path only. The wide master uses baseline eyeline and framing points. Unverified checks are excluded from the score.")
        if (review.extraChecks.isNotEmpty()) Body("Additional guidance carries no points.")
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Hairline))
}

@Composable
private fun Summary(review: TakeReview) {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val progress by animateFloatAsState(if (started) review.totalScore / 100f else 0f, tween(820), label = "Score")
    val tone by animateColorAsState(review.tone(), label = "Verdict")
    Row(Modifier.fillMaxWidth().glass(26.dp).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.size(94.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val stroke = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(Color.White.copy(.16f), style = stroke)
                drawArc(tone, -90f, 360 * progress, useCenter = false, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(review.scoreText(), color = Paper, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("/ 100", color = Muted, fontSize = 12.sp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label("Continuity")
            Text(review.verdict(), color = tone, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            Body(title(review.shotTitle), Paper)
        }
    }
}

@Composable
private fun Timeline(take: Take) {
    val events = take.review.crossingEvents
    val start = take.startMs
    val duration = take.durationMs.coerceAtLeast(1)
    fun fraction(time: Long) = ((time - start) / duration.toFloat()).coerceIn(0f, 1f)
    var cursor by remember(take.path) {
        mutableFloatStateOf(events.firstOrNull()?.let { fraction(it.startMs + it.durationMs / 2) } ?: 1f)
    }
    val pose = take.poseAt(cursor)
    val active = events.firstOrNull { event ->
        pose != null && pose.timestampMs in event.startMs..event.endMs
    }
    val crossColor = if (take.review.intentionalCross) Color(0xFF9DCBFF) else Coral
    val tint = when {
        pose?.trackingState != TrackingState.TRACKING -> Muted
        active != null -> crossColor
        take.review.lineCheck.inconclusive -> Muted
        else -> Mint
    }
    Column(Modifier.fillMaxWidth().glass(26.dp, dense = true).padding(15.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Label("Camera path", Paper)
            TimeLabel("${seconds((cursor * duration).toLong())} / ${seconds(take.durationMs)}", tint)
        }
        Spacer(Modifier.height(10.dp))
        AxisMap(take.actors, pose, take.legalSide, tint,
            Modifier.fillMaxWidth().height(146.dp).clipToBounds().background(Color.Black.copy(.16f)), take.path)
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxWidth().padding(horizontal = 7.dp).height(8.dp)) {
                val width = size.width
                val y = center.y
                drawLine(if (take.review.lineCheck.inconclusive) Muted else Mint,
                    Offset(0f, y), Offset(width, y), size.height, StrokeCap.Round)
                for (event in events) {
                    drawLine(crossColor, Offset(fraction(event.startMs) * width, y),
                        Offset(fraction(event.endMs) * width, y), size.height, StrokeCap.Round)
                }
            }
            val scrub=androidx.compose.material3.rememberSliderState(cursor)
            LaunchedEffect(cursor) { scrub.value=cursor }
            Slider(state = scrub, onValueChange = { scrub.value=it; cursor = it }, enabled = take.durationMs > 0,
                colors = SliderDefaults.colors(thumbColor = Paper, activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "Scrub camera path"
                    stateDescription = seconds((cursor * duration).toLong())
                })
        }
        if (events.isEmpty()) {
            Body(if (take.review.lineCheck.inconclusive) "Not enough tracking to verify the line."
                else "No sustained crossings detected.", tint)
        } else {
            events.forEach { event ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button,
                    onClickLabel = "Jump to crossing") { cursor = fraction(event.startMs + 1) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(crossColor)
                    Column(Modifier.weight(1f)) {
                        Text("${seconds(event.startMs - start)} – ${seconds(event.endMs - start)}",
                            fontSize = 14.sp, color = Paper, fontWeight = FontWeight.SemiBold)
                        Text("${meters(event.maxCrossDepthMeters)} maximum depth", color = Muted, fontSize = 13.sp)
                    }
                    Symbol(Glyph.Next, 16.dp)
                }
            }
        }
    }
}

@Composable
private fun CheckRow(name: String, check: CheckOutcome) {
    var expanded by remember { mutableStateOf(false) }
    val tone = when {
        check.inconclusive -> Muted
        check.passed -> Mint
        else -> Coral
    }
    Column(Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
        .clickable(role = Role.Button) { expanded = !expanded }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(26.dp).background(tone.copy(.13f), CircleShape), contentAlignment = Alignment.Center) {
                Symbol(when {
                    check.inconclusive -> Glyph.Info
                    check.passed -> Glyph.Check
                    else -> Glyph.Alert
                }, 15.dp, tone)
            }
            Text(name, color = Paper, fontWeight = FontWeight.Medium, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(when {
                check.inconclusive -> "Unverified"
                check.weight > 0 -> "${check.earnedPoints} / ${check.weight}"
                check.passed -> "Pass"
                else -> "Review"
            }, color = tone, fontSize = 13.sp)
            Box(Modifier.rotate(if (expanded) 180f else 0f)) { Symbol(Glyph.Down, 16.dp, Muted) }
        }
        AnimatedVisibility(expanded) {
            Box(Modifier.padding(top = 12.dp)) { Body(check.reason) }
        }
    }
}
