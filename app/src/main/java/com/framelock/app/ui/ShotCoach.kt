package com.framelock.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.framelock.app.FinderState
import com.framelock.core.model.*

@Composable
internal fun ShotCoach(state: FinderState, demo: Boolean, faces: Boolean,
                       onFaces: (Boolean) -> Unit, back: () -> Unit, grid: () -> Unit) {
    val shot = state.shot
    val a = state.scene.actorAName
    val b = state.scene.actorBName
    val other = if (shot.subject == SubjectFocus.ACTOR_A) b else a
    val pair = shot.subject == SubjectFocus.BOTH
    Page("Shot coach", title(shot.title), back) {
        Label("01   /   Position", Lime)
        Body(when {
            demo -> "In AR guide, scan the floor. Aim the green circle by $a’s feet, then $b’s. Keep their marks at least 30 cm apart."
            state.actors.b == null -> "Sweep the phone slowly over a textured floor. Aim the green circle at " +
                (if (state.actors.a == null) "$a’s feet, then $b’s." else "$b’s feet, at least 30 cm from $a.")
            !state.hasLock -> "Stand more than 25 cm from the line between the actors. Lock your side before tracking."
            else -> "Keep both actors on their marks. Stay on the green side of the map and stop moving if tracking drops."
        }, Paper)
        Column(Modifier.fillMaxWidth().glass().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("02   /   Frame " + shot.subjectName, Lime)
            Body(when (shot.shotSize) {
                ShotSize.EXTREME_WIDE -> "Show the location. Keep the actors small against a clear background."
                ShotSize.WIDE -> "Start far enough back to include the full bodies and some space around their feet."
                ShotSize.MEDIUM_WIDE -> "Frame from mid-thigh up. Keep hands visible during gestures."
                ShotSize.MEDIUM -> "Frame from the waist up. Leave room for gestures."
                ShotSize.MEDIUM_CLOSE_UP -> "Frame from the chest up. Keep the eyes near the upper third."
                ShotSize.CLOSE_UP -> "Fill the frame with the face. Leave a little room above the hair."
                ShotSize.OVER_THE_SHOULDER -> "Stand just behind $other. Keep a sliver of shoulder on one edge and focus on ${shot.subjectName}."
            }, Paper)
            Body(if (pair) "Place one actor on each vertical grid line. Ask them to turn slightly toward each other."
                else "Ask ${shot.subjectName} to look toward $other. Leave more space in front of their gaze than behind their head.")
            Action("Show framing grid", Glyph.Grid, onClick = grid)
        }
        Label("03   /   Camera style", Lime)
        Body(when (shot.angle) {
            ShotAngle.EYE_LEVEL -> "For a natural conversation, hold the lens at eye height and keep the horizon level."
            ShotAngle.HIGH_ANGLE -> "For a vulnerable look, lift the lens above eye level and angle down slightly."
            ShotAngle.LOW_ANGLE -> "For a stronger presence, lower the phone to chest height and tilt up slightly."
            ShotAngle.DUTCH -> "For tension, tilt the horizon deliberately and match that tilt across takes."
        }, Paper)
        Body("Rest your elbows against your ribs. Hold still for two seconds before and after the action.")
        if (!demo) {
            Column(Modifier.fillMaxWidth().glass().padding(vertical = 6.dp)) {
                ToggleRow("Check faces locally", faces, onFaces)
                Box(Modifier.padding(16.dp)) {
                    Body(if (pair) "Choose a single-actor shot in Shots to get live face tips. Ask permission first."
                        else "With permission, tap Start tracking and show one face. Images are checked on this phone and discarded. Actor marks stay fixed.")
                }
            }
        }
    }
}
