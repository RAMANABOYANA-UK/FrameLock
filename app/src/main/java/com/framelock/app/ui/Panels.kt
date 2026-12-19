package com.framelock.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framelock.app.FinderState
import com.framelock.app.LineWarning
import com.framelock.core.continuity.ActionLine
import com.framelock.core.model.ActorSetup
import com.framelock.core.model.LegalSide

@Composable
internal fun Page(
    heading: String, context: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        listOf(Ink.copy(.74f), Ink.copy(.93f), Ink.copy(.98f))
    )).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RoundAction(Glyph.Back, "Back", onClick = onBack)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Label(context, Lime)
                    Text(heading, color = Paper, fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp, letterSpacing = (-.6).sp)
                }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content)
        }
    }
}

@Composable
internal fun ShotList(state: FinderState, demo: Boolean, onBack: () -> Unit, newPlan: () -> Unit, select: (Int) -> Unit) {
    Page("Shot list", if (demo) "Rehearsal" else "Live AR", onBack) {
        Text(state.scene.title, color = Paper,
            fontSize = 19.sp, fontWeight = FontWeight.Medium)
        Action("New scene", Glyph.Slate, primary = false, onClick = newPlan)
        state.scene.shots.forEachIndexed { i, shot ->
            val active = i == state.shotIndex
            val count = state.takes.count { it.review.shotNumber == shot.shotNumber }
            Column(Modifier.fillMaxWidth().glass()
                .then(if (active) Modifier.border(1.4.dp, Lime, RoundedCornerShape(22.dp)) else Modifier)
                .clickable(role = Role.Button) { select(i) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(still(shot.subject.ordinal)), null,
                        Modifier.size(82.dp, 76.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Label("Shot ${two(shot.shotNumber)}", if (active) Lime else Muted)
                        Text(title(shot.title), fontWeight = FontWeight.SemiBold, color = Paper, fontSize = 18.sp)
                        Text((if (shot.shotNumber in state.locked) "Locked" else "Not locked") +
                            "  ·  $count ${if (count == 1) "take" else "takes"}", color = Muted, fontSize = 13.sp)
                    }
                    if (active) Symbol(Glyph.Check, 20.dp, Lime) else Symbol(Glyph.Next, 17.dp, Muted)
                }
                if (active) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                    Box(Modifier.padding(16.dp)) {
                        Body("Focus on ${shot.subjectName}. " + shot.notes.ifBlank {
                            "Keep the same screen direction across the cut."
                        })
                    }
                }
            }
        }
        Body(if (demo) "Choose a reference frame to rehearse camera movement around the table."
            else "The images are framing references. Place actor A first, then B. All shots share their marks.")
    }
}

@Composable
internal fun Takes(state: FinderState, demo: Boolean, onBack: () -> Unit, open: (Int) -> Unit) {
    Page("Reviews", if (demo) "Demo session" else "Live AR session", onBack) {
        if (state.takes.isEmpty()) {
            Column(Modifier.fillMaxWidth().glass().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Symbol(Glyph.Reviews, 36.dp, Lime)
                Text("Your first take", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Paper)
                Body(if (demo) "Play the demo to see when the camera crosses the line. Move through the path and try a safer route."
                    else "Mark both actors, lock the camera side and start a take. End it to see your camera path and continuity score.")
                Action("Back to viewfinder", Glyph.Mark, onClick = onBack)
            }
        } else {
            for (index in state.takes.indices.reversed()) {
                val take = state.takes[index]
                val review = take.review
                Row(Modifier.fillMaxWidth().glass().clickable(role = Role.Button) { open(index) }.padding(17.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Label("Shot ${two(review.shotNumber)}  /  Take ${two(take.number)}")
                        Text(title(review.shotTitle), color = Paper, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("${seconds(take.durationMs)}  ·  ${review.verdict()}", fontSize = 13.sp, color = Muted)
                    }
                    Text(review.scoreText(), color = review.tone(), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Symbol(Glyph.Next, 16.dp)
                }
            }
            Body(if (demo) "Demo scores stay in this session." else "Find saved reviews in AR history on the home screen.")
        }
    }
}

@Composable
internal fun MapDetail(state: FinderState, onBack: () -> Unit) {
    Page("Action line", "Shot ${two(state.shot.shotNumber)}  /  Top view", onBack) {
        val marks = state.actors
        val a = marks.a ?: return@Page
        val b = marks.b ?: return@Page
        val evaluation = state.evaluation
        val color = Color(state.warning.color)
        AxisMap(marks, state.pose, evaluation?.legalSide, color,
            Modifier.fillMaxWidth().aspectRatio(1.2f).glass(28.dp, dense = true),
            smooth = state.replayDurationMs > 0)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (!state.hasLock) "Not locked" else state.warning.label,
                fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = color)
            if (evaluation != null && state.ready) TimeLabel("${meters(evaluation.absoluteDistanceMeters)} to line")
        }
        Body("A and B are ${meters(ActionLine.axisLengthMeters(ActorSetup(actorA = a, actorB = b)))} apart. The dashed line connects them. The dot shows your camera and the cone shows where it points.")
        Body(when {
            !state.ready -> "Move slowly until tracking resumes."
            !state.hasLock -> "Lock the shot to set your camera side."
            state.warning == LineWarning.PLANNED -> "This shot allows an intentional crossing."
            else -> "Keep the camera outside the red area, on the ${if (evaluation?.legalSide == LegalSide.RIGHT) "right" else "left"} of the line from A to B."
        })
        Action("Back to viewfinder", onClick = onBack)
    }
}

@Composable
internal fun ToggleRow(name: String, on: Boolean, toggle: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = toggle)
        .padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = Paper, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor=Lime,checkedThumbColor=Ink))
    }
}

@Composable
internal fun Tools(state: FinderState, demo: Boolean, grid: Boolean, haptics: Boolean, safe: Boolean,
                   checkFaces: Boolean, onCheckFaces: (Boolean) -> Unit,
                   onBack: () -> Unit, onGrid: (Boolean) -> Unit, onHaptics: (Boolean) -> Unit,
                   onRoute: (Boolean) -> Unit, onIntentional: (Boolean) -> Unit, onLock: (Boolean) -> Unit,
                   onReset: () -> Unit) {
    Page("Camera tools", if (demo) "Demo session" else "Live AR", onBack) {
        Label("Viewfinder")
        Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
            ToggleRow("Rule of thirds", grid, onGrid)
            ToggleRow("Vibrate on crossing", haptics, onHaptics)
        }
        Label("Shot ${two(state.shot.shotNumber)}  /  ${title(state.shot.title)}")
        Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
            ToggleRow("Intentional cross", state.shot.intentionalLineCross, onIntentional)
            Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                Body("Allow a deliberate change of side for this shot. The path still shows the crossing.")
            }
        }
        if (demo) {
            Label("Rehearsal")
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                ToggleRow("Safe route", safe, onRoute)
                Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    Body(if (safe) "Turn back before reaching the line."
                        else "Walk around the table and cross the line at 4.8 seconds.")
                }
            }
            Body("The demo uses reference stills and a simulated camera path. Choose Live AR to use your phone’s camera.")
        } else {
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                ToggleRow("Check faces locally", checkFaces, onCheckFaces)
                Box(Modifier.padding(16.dp)) {
                    Body("With your actors’ permission, estimate eyeline and framing on single-subject shots. During tracking, this phone samples the preview, discards each image and uses the last eight results for review.")
                }
            }
            Label("Actor marks")
            Body("Aim at the floor and tap each actor’s position, at least 30 cm apart. Stand more than 25 cm from the line to lock your side.")
            val ready = state.ready && state.actors.b != null && !state.actors.refining
            Action("Lock this shot here", Glyph.Lock, enabled = ready) { onLock(false) }
            Action("Lock all from master", Glyph.Lock, primary = false, enabled = ready) { onLock(true) }
            Action("Reset live session", Glyph.Retry, primary = false, onClick = onReset)
        }
        Body("FrameLock tracks camera movement. No video or audio is saved. AR reviews are saved on this phone.")
    }
}

@Composable
internal fun ConfirmReset(onBack: () -> Unit, onReset: () -> Unit) {
    Page("Reset live session?", "Camera tools", onBack) {
        Body("This clears both actors, shot locks and live take reviews. Demo reviews stay available.")
        Action("Reset live session", Glyph.Retry, onClick = onReset)
        Action("Cancel", primary = false, onClick = onBack)
    }
}
